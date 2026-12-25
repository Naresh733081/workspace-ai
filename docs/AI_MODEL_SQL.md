# Google AI SQL assistant

This is an isolated experimental endpoint. The existing `POST /api/ai/chat` Ollama/rules flow is unchanged.

## Configuration

Set these environment variables before starting the service:

```text
AI_MODEL_ENABLED=true
GOOGLE_AI_API_KEY=<server-side-key>
GOOGLE_AI_MODEL=gemma-3-27b-it
```

Optional limits are `AI_MODEL_MAX_ROWS` (default `20`) and `AI_MODEL_STATEMENT_TIMEOUT_MS` (default `10000`). The API key must never be placed in the React application.

## Endpoint

```http
POST http://localhost:8080/api/ai/model/chat
Content-Type: application/json
```

```json
{
  "question": "Show the top five execution departments by bill count",
  "queryState": "{}"
}
```

The model receives only the bill-table schema and returns a JSON SQL draft. Before PostgreSQL execution, the backend requires:

- one `SELECT` statement only;
- the approved `works.nidhi_wms_dashboard_pr_bill` table only;
- named parameters for values;
- the current financial-year filter;
- explicit columns instead of `SELECT *`;
- a maximum of 20 rows by default;
- a read-only transaction and PostgreSQL statement timeout.

The endpoint returns the same `AiResponse` contract used by the existing assistant, so the UI can switch endpoints later without changing its response renderer.
