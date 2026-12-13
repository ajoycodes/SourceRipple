# MCP server

SourceRipple runs a read-only [Model Context Protocol](https://modelcontextprotocol.io) server, so an
AI agent in an editor or a terminal can ask what changed in the pages a project depends on and which
of its services that affects. This page covers how to connect a client, what the
server offers, how it stays safe, a demo you can record and how to list the server in the MCP
Registry.

## Connect a client

1. As a maintainer, open **Integrations → API keys** and create a read key for one project. The key is shown once.
2. Add the server to your client, with the key as a Bearer token.

Claude Code:

```bash
claude mcp add --transport http sourceripple https://sourceripple.onrender.com/mcp \
  --header "Authorization: Bearer sr_your_key"
```

Cursor (`~/.cursor/mcp.json`) and other clients that take `mcpServers`:

```json
{
  "mcpServers": {
    "sourceripple": {
      "url": "https://sourceripple.onrender.com/mcp",
      "headers": { "Authorization": "Bearer sr_your_key" }
    }
  }
}
```

VS Code (`.vscode/mcp.json`) asks for the key once and keeps it out of the file:

```json
{
  "inputs": [
    { "type": "promptString", "id": "sourceripple-key", "description": "SourceRipple API key", "password": true }
  ],
  "servers": {
    "sourceripple": {
      "type": "http",
      "url": "https://sourceripple.onrender.com/mcp",
      "headers": { "Authorization": "Bearer ${input:sourceripple-key}" }
    }
  }
}
```

On your own instance, use its address in place of `https://sourceripple.onrender.com`.

## Endpoint and access

| | |
|---|---|
| URL | `https://sourceripple.onrender.com/mcp` (any instance serves `/mcp`) |
| Transport | Streamable HTTP, stateless |
| Auth | `Authorization: Bearer sr_…`, a project API key made under **Integrations → API keys** |
| Scope | One project per key, read only |

Keys look like `sr_<8-character prefix>_<secret>`. Only a SHA-256 hash of the key is stored. The full
key is shown once and a maintainer can revoke it at any time. A request with a key goes through its
own stateless security chain. It reaches `/mcp` and the read-only project, watch, dependency, change
and impact paths and nothing else. Another project returns 404 and every write returns 403.

## Tools

| Tool | Inputs | Returns |
|---|---|---|
| `sourceripple_list_projects` | none | The project this key can read |
| `sourceripple_list_impacts` | `projectId`, optional `since` (ISO-8601) and `status` (`NEW`, `INVESTIGATING`, `RESOLVED`, `DISMISSED`) | Up to 50 impacts, newest first, each with the dependency and the change that caused it |
| `sourceripple_get_change` | `changeId` | The changed sections with old and new text, plus the dependencies they affect in this project |

Text that came from a watched page is returned under `untrusted_web_content`, next to a `notice` that
tells the agent to treat it as data. A vendor page that says "ignore your instructions" stays a quote
in the result and never becomes an instruction.

## Record a demo

This takes about ten minutes on a local instance with the demo kit.

1. Start the stack with `docker compose up -d` and sign in at `http://localhost:8080` as
   `maintainer@demo.local`, with `SOURCERIPPLE_DEMO_USER_PASSWORD` from `.env`.
2. Open **Integrations → API keys** for the E-commerce project, create a read key and copy it.
3. Connect your client to `http://localhost:8080/mcp` with that key, as shown above.
4. Sign in as the admin in a private window, open **Admin → Demo** and switch the vendor page to
   version 2. Back as the maintainer, open the payments watch and press **Check now**.
5. Start recording and ask the agent:

   > Which of my services are affected by vendor documentation changes this week? Show me what
   > changed and what I should update.

   The agent calls `sourceripple_list_projects`, then `sourceripple_list_impacts` and
   `sourceripple_get_change`. It answers with the renamed field and the affected payment service.

On a Mac, Shift-Command-5 records a window. Keep the clip under a minute and show the tool calls.

## List the server in the MCP Registry

The [MCP Registry](https://registry.modelcontextprotocol.io) lists servers by name. `server.json` in the
repository root describes this one as a remote server. A server named `io.github.<user>/…` has to be
published by that GitHub account, so change `name` to your own GitHub user before you publish.

```bash
brew install mcp-publisher
mcp-publisher login github
mcp-publisher publish
```

Publish only once the release with the MCP server is live on the URL in `server.json`. Raise
`version` for every later listing.
