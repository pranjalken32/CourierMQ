# CourierMQ

CourierMQ delivers webhooks for services that don't want to maintain their own retry queues. Register an endpoint, publish an event, and inspect what happened. Failed deliveries retry automatically. If retries run out, replay the delivery from the console.

![CourierMQ console with deliveries, the publish and register forms, and the endpoint list](docs/screenshots/console-overview.png)

## Run it

You'll need Docker with Compose v2. On Windows, use Docker Desktop in Linux container mode. Open a terminal in the folder containing `docker-compose.yml`.

```sh
cp .env.example .env
openssl rand -hex 32
openssl rand -hex 32
```

In PowerShell, use `Copy-Item .env.example .env`. If you don't have OpenSSL, run this twice:

```powershell
$bytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
-join ($bytes | ForEach-Object { $_.ToString('x2') })
```

In `.env`, put one value in `COURIERMQ_ADMIN_TOKEN` and the other in `GRAFANA_ADMIN_PASSWORD`. Then build and start:

```sh
docker compose up --build --wait
```

- [Console](http://localhost:8080/): paste your admin token and click **Connect**.
- [Swagger UI](http://localhost:8080/swagger-ui.html): click **Authorize** and paste the token.
- [Grafana](http://localhost:3000/): sign in as `admin` with your Grafana password and open **CourierMQ Delivery**.
- [Prometheus](http://localhost:9090/): scrapes `/actuator/prometheus`.

To change host ports, set `COURIERMQ_PORT`, `GRAFANA_PORT`, or `PROMETHEUS_PORT` in `.env`. The demo receiver URL still uses port 8080 inside the app container.

## See a retry and a replay

1. Register the **Flaky** demo endpoint from the console, leave the event type as `order.created` and keep **Max retries** at 2. Publish the sample event. Open the delivery to see the two 503s followed by a 204.
2. Register the **Fail** demo endpoint with **Max retries** set to 0. Publish another event and look for the new **DLQ** entry. Click **Replay** once Kafka has accepted the dead-letter record. The demo still fails, so the delivery returns to DLQ with one more attempt in its history.
3. The **OK** demo endpoint returns 204 on the first attempt. All three receivers run inside CourierMQ, so you don't need any external accounts or services.

Each delivery row draws one small box per attempt. Pale dashed boxes are failed attempts and the solid one is the attempt that succeeded. Click an event name to see the delivery, event, and endpoint IDs and the result of every attempt. In this Flaky delivery, attempts 1 and 2 got a 503 and attempt 3 got a 204:

![A delivered row opened to show three attempts: two 503s, then a 204](docs/screenshots/console-delivery-detail.png)

The **DLQ** tab lists deliveries that ran out of retries, each with a **Replay** button. The `payment.failed` row used all 10 retries. The `refund.issued` row has two attempts because it was replayed once and failed again.

![The DLQ tab with seven dead-lettered deliveries and their Replay buttons](docs/screenshots/console-dlq.png)

Grafana's **CourierMQ Delivery** dashboard plots delivery outcomes per minute and p95 webhook latency:

![Grafana dashboard with delivery outcomes per minute and p95 latency](docs/screenshots/grafana-dashboard.png)

## API examples

Run these from a Bash shell. Use Swagger or the console if you're on PowerShell.

![Swagger UI listing the event, endpoint, delivery, and demo receiver endpoints](docs/screenshots/swagger-ui.png)

```sh
set -a; . ./.env; set +a
base=http://localhost:8080/api/v1
demo_secret=$(openssl rand -hex 24)

curl -fsS "$base/endpoints" \
  -H "Authorization: Bearer $COURIERMQ_ADMIN_TOKEN" \
  -H 'Content-Type: application/json' \
  -d "{\"url\":\"http://127.0.0.1:8080/demo/receiver/ok\",\"secret\":\"$demo_secret\",\"eventTypes\":[\"order.created\"],\"rateLimitRpm\":60,\"maxRetries\":2}"

curl -fsS "$base/events" \
  -H "Authorization: Bearer $COURIERMQ_ADMIN_TOKEN" \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: order-42-created' \
  -d '{"type":"order.created","payload":{"orderId":"42"}}'

curl -fsS "$base/deliveries" -H "Authorization: Bearer $COURIERMQ_ADMIN_TOKEN"
```

Publishing returns `202` with the event ID and the number of matching endpoints. An optional idempotency key keeps the same event ID for the same type and JSON for 24 hours; reusing it with a different request returns `409`. Use a different key for each new event.

To list dead-lettered deliveries, use `GET /api/v1/deliveries?status=DLQ`. Requeue a published dead letter with `POST /api/v1/deliveries/{id}/replay`. Endpoint and delivery lists return up to 100 recent records. See Swagger for the full API.

## How delivery works

```mermaid
flowchart LR
    Client --> API["Spring Boot API"]
    API -->|reserve event ID| Redis
    API -->|persist event + matches| MongoDB
    MongoDB -->|schedule deliveries| Kafka["Kafka: couriermq.deliveries"]
    Kafka --> Worker
    Worker -->|check RPM| Redis
    Worker -->|signed POST| Receiver
    Worker -->|attempt + next due time| MongoDB
    MongoDB -->|retries exhausted| DLQ["Kafka: couriermq.dlq"]
    API -->|replay dead letter| MongoDB
    Worker --> Prometheus --> Grafana
```

MongoDB keeps the event's target list, delivery state, and attempt history. The scheduler dispatches due work to Kafka and reschedules it if a worker doesn't claim it. A worker lease keeps duplicate Kafka notifications from starting the same attempt at the same time. A crash after the receiver accepts a POST but before the attempt is recorded can still cause a duplicate POST. Treat delivery as **at least once** and deduplicate processing with `X-CourierMQ-Delivery-Id`.

Each POST includes `X-CourierMQ-Signature: t=<unix-seconds>,v1=<hex>`, `X-CourierMQ-Delivery-Id`, and `X-CourierMQ-Event-Type`. The signed bytes are the UTF-8 timestamp, a period, and the **raw request body**, in that order. Verify with HMAC-SHA256 using the endpoint secret, compare in constant time, and reject stale timestamps before processing. Don't reserialize the JSON before verification.

Any 2xx response counts as a success. Other statuses and network failures retry with backoff (2 seconds, 4 seconds, 8 seconds, up to 60 seconds). A full Redis rate-limit window delays a delivery without spending its retry budget. Replay resets that budget but not the audit history or delivery ID.

## Development and deployment

```sh
mvn test              # Java 21 and Maven 3.9+
docker compose down   # Keeps local data volumes
```

To register real receivers, set `COURIERMQ_ALLOWED_HOSTS` to a comma-separated list of trusted HTTPS hostnames. Redirects and arbitrary HTTP URLs are not allowed. Only opt in hosts whose DNS and network destinations you control. Set `COURIERMQ_DEMO_ENABLED=false` when you don't need the demo endpoints.

The Compose stack is for local use. Published ports bind to loopback, and Kafka, Redis, and MongoDB run on a private Docker network with no published ports. Before exposing it, use TLS and network restrictions, protect the shared admin token and monitoring endpoints, and secure the data stores. MongoDB stores signing secrets and event payloads; protect its data and backups, and add retention appropriate to your use case. The single-broker stack is not highly available.

MIT license.
