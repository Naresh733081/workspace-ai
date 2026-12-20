# Local Ollama assistant

The backend exposes a JWT-protected endpoint at `POST /api/ai/chat`.
Ollama interprets the question into a small allow-listed intent; the Spring Boot dashboard service then executes the existing read-only query. The model never receives database access and never generates SQL.

## Configuration

The defaults use the local Ollama server and `qwen2.5:1.5b`:

```properties
OLLAMA_BASE_URL=http://localhost:11434
OLLAMA_MODEL=qwen2.5:1.5b
```

Override these environment variables when needed. Verify Ollama first:

```powershell
ollama list
ollama run qwen2.5:1.5b
```

## Postman request

Log in through the existing auth endpoint and copy the access token. Send:

```http
POST http://localhost:8080/api/ai/chat
Authorization: Bearer <access-token>
Content-Type: application/json
```

```json
{
  "question": "Does my DDO have any pending bills?",
  "queryState": "{}"
}
```

The response includes `intent`, `presentation`, `financialYear`, and `data`. `data` is either the existing dashboard summary projection or up to 100 bill-detail rows. The backend always applies the current financial year and the existing dashboard status mapping (`pending`/`approved but not paid` becomes `UNPAID`, backed by `S03` + `Approved Not paid`).

The endpoint is authenticated by the existing catch-all security rule. It is read-only and does not add a write path. `queryState` is accepted so the React client can send structured conversation state as follow-up support is expanded.
