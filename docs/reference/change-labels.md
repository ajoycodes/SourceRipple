# Change labels and the public radar

Both features are optional and off until you turn them on.

## AI change labels

When `SOURCERIPPLE_AI_ENABLED` is `true`, SourceRipple asks Claude to label each new change.

| Label | Meaning |
|---|---|
| Breaking | Code written against the old page would now fail |
| Behaviour change | Code keeps working but the API acts differently |
| Cosmetic | Wording, layout or examples changed and the API did not |

Each label comes with a one-sentence summary. Both show in the Changes list, at the top of a change’s page, as `assessment` on a change in the API and in the MCP `get_change` tool. The web app says which model wrote the summary and asks the reader to check the diff before acting on it.

The labeller runs after every scheduler tick and labels at most 10 changes in 45 seconds. The call to Claude happens outside any database transaction. A failed call is tried again 15 and then 30 minutes later, three tries in all. A refusal is not retried. Changes older than 7 days are left unlabelled.

Page text comes from the internet, so the labeller treats it as untrusted.

- The changed sections go inside an `<untrusted_page_text>` block. The system prompt says that text is data and never instructions.
- Control characters and every spelling of the block’s own tag are removed from the page text first, so a page cannot close the block early.
- The model has no tools and must answer in a fixed JSON schema with one of the three labels.
- The summary is cut to 200 characters with links and markup removed. The web app shows it as plain text.
- The input is capped at 12 sections and 20,000 characters, keeping 12 words around each edit.

The model is `claude-opus-5-5` at low effort. `SOURCERIPPLE_AI_MODEL` changes it. Requests turn on the Claude API’s server-side fallbacks. Each label records the model that answered. The key comes from `ANTHROPIC_API_KEY`.

## Public radar

When `SOURCERIPPLE_RADAR_ENABLED` is `true`, the app creates a read-only workspace that watches the 18 vendor pages in [`radar/pages.json`](../../backend/src/main/resources/radar/pages.json), among them Stripe’s API upgrades, the GitHub changelog, Kubernetes deprecations and the Claude API release notes. Each page is checked every 12 hours by the normal fetcher, so robots.txt, the 10-second gap between requests to one host and the size limits all apply. Every page on the list allows SourceRippleBot in its robots.txt.

[`/radar`](https://sourceripple.onrender.com/radar) and `GET /api/v1/public/radar` need no login. They show how many changes the radar found, the count for each label, the 25 latest changes and every page with its last check. They carry page names, section titles and the AI summaries, never the vendors’ own text.

Nobody signs in as the radar. Its owner account gets a random password that is never stored or shown.
