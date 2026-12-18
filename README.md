# Correcta Evaluation Criteria LLM Gateway

Spring Boot (Kotlin) service that rates a submission's source code against its evaluation criteria with an LLM,
through Spring AI. It talks to the other services through RabbitMQ. It has no database.

```text
core-service --RabbitMQ--> evaluation-criteria-llm-gateway --HTTP--> LLM (OpenAI-compatible)
core-service <--RabbitMQ-- evaluation-criteria-llm-gateway
```

For each dispatch:

1. `DispatchLlmGatewayListener` consumes a `DispatchLlmGatewayRequest` from the queue
   `evaluation-llm-gateway.evaluation-dispatch-llm-gateway`.
2. `CriteriaEvaluationService` publishes `CRITERIA_EVALUATION_STARTED` (sequence 1).
3. It calls the LLM once with the system prompt `prompts/system-message.st` and the user prompt
   `prompts/user-message.st`, filled with the language, harness, statement, criteria (as JSON) and source code.
4. `CriteriaResultParser` reads the LLM output as the JSON array the system prompt defines (section 9) and validates it.
5. `SourceBlockCloser` extends the line ranges of the evidences so they do not leave a `{` block open.
6. It publishes `CRITERIA_EVALUATION_COMPLETED` (sequence 2) with one result per criterion.

If any step fails, the listener retries the whole dispatch. After the last attempt, `CriteriaEvaluationFailedRecoverer`
publishes `CRITERIA_EVALUATION_FAILED` (sequence 2) and dead-letters the message to `<queue>.dlq`.

## Stack

- Kotlin 1.9, Java 17, Spring Boot 3.4
- Spring AMQP (RabbitMQ), JSON messages (`RabbitConfig`)
- Spring AI 1.1 with the OpenAI starter. Any OpenAI-compatible API works, for example OpenRouter.
  Only the chat model is enabled.
- Actuator health probes are the only HTTP surface.

## Layout

```text
src/main/kotlin/io/correcta/evaluation/criteria/llmgateway/
  EvaluationCriteriaLlmGatewayApplication.kt
  config/                       Beans (clock, RabbitMQ message converter, Spring AI ChatClient)
  messaging/dispatch/           RabbitMQ topology, DispatchLlmGatewayListener, CriteriaEvaluationFailedRecoverer,
                                request models
  messaging/event/              EvaluationEventPublisher, event models
  service/                      CriteriaEvaluationService, CriteriaResultParser, SourceBlockCloser
src/main/resources/prompts/     System and user prompts (PT-BR)
```

## LLM output handling

`CriteriaResultParser` rejects the output, and so fails the attempt, when:

- it is not the JSON array of the contract (a Markdown code block around it is accepted and removed);
- a criterion of the dispatch is missing, a criterion is rated twice, or an unknown criterion is rated;
- a score is outside 0..1, an impact is outside -1..1, or a position is invalid.

Scores and impacts are rounded to 2 decimals (half up). Positions follow core-service's `SourcePosition.parse`
rules: `line:col-line:col` or `line-line`, counted from 1. A column position that spans several lines becomes
a whole-line range.

`SourceBlockCloser` extends a `a-b` range whose lines open more braces than they close down to the line that closes
them. Braces in strings, character literals and comments do not count. Column ranges, ranges past the end of the
source and blocks that never close stay as the LLM wrote them.

## Messaging

The RabbitMQ topology (`DispatchMessaging`) is the same as in core-service (`EvaluationMessaging`).
Keep both copies identical: RabbitMQ refuses a queue declared again with other arguments.

The request models in `messaging/dispatch/models` copy core-service's `DispatchLLMGatewayRequest` and
`AssessmentCriterionView`. Change both together.

Events go to the exchange `correcta.evaluations` with the routing key `evaluation.events`, so they land in the queue
`evaluation-orchestrator.evaluation-events`, which core-service also reads the runner's events from.

- The body is JSON, with the subtype name in `type` and no Java type headers.
- The message id is `<dispatcherId>:criteria:<sequenceNumber>`, so it never matches a runner event of the same dispatch.
- The correlation id is the `dispatcherId`.
- Every publish waits for the broker confirm (`correcta.evaluation-events.confirm-timeout`, default `10s`).
- The event models in `messaging/event/models` copy core-service's `EvaluationEvent`. Change both together.

Every attempt publishes the same message ids. core-service skips an event it already applied, so retries and
redeliveries of the at-least-once outbox change nothing twice. If the failure event cannot be published, the message
is still dead-lettered, and core-service keeps the criteria `RUNNING` until someone replays it.

## Configuration

| Variable | Default | Use |
| --- | --- | --- |
| `ENV_RABBITMQ_URL` | none (`local` profile: `amqp://correcta:local-correcta@localhost:5672`) | RabbitMQ address |
| `ENV_RABBITMQ_LISTENER_AUTO_STARTUP` | `true` | Start consumers at boot |
| `ENV_RABBITMQ_LISTENER_PREFETCH` | `1` | Prefetch per consumer |
| `ENV_RABBITMQ_LISTENER_CONCURRENCY` | `1` | Consumers per listener |
| `ENV_RABBITMQ_LISTENER_MAX_CONCURRENCY` | `4` | Most consumers per listener |
| `ENV_RABBITMQ_LISTENER_MAX_ATTEMPTS` | `3` | Tries before a message is dead-lettered (backoff 1 s, x2, at most 30 s) |
| `ENV_LLM_BASE_URL` | `https://api.openai.com` (`local` profile: `https://openrouter.ai/api`) | OpenAI-compatible API |
| `ENV_LLM_API_KEY` | none | API key |
| `ENV_LLM_MODEL` | `gpt-4o-mini` | Chat model |
| `ENV_LLM_TEMPERATURE` | `0.0` | Sampling temperature |

## Run

```bash
SPRING_PROFILES_ACTIVE=local ENV_LLM_API_KEY=... ./gradlew bootRun
```

The `Dockerfile` builds the boot jar and runs it on Java 17 as user 1000, on port 8080.

## Test

```bash
./gradlew test
```

Tests need no broker and no LLM: the listeners stay stopped and the chat model is never called.
`CriteriaResultParserTests` and `SourceBlockCloserTests` cover output validation and range closing.

## Release

Each push to `main` runs `.github/workflows/release.yml`. The workflow builds and pushes the image
`docker.correcta.staily.dev/correcta/evaluation-criteria-llm-gateway:sha-<short sha>`. Then it sets that tag in the
production overlay of `CorrectaIFBA/infra`. There is no staging overlay for this app.
