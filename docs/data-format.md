# Data format

Imports read these column positions:

- Blocks CSV: block number at column 1 (`[0]`), miner address at column 10 (`[9]`), gas limit at column 15 (`[14]`), gas used at column 16 (`[15]`), Unix timestamp at column 17 (`[16]`), transaction count at column 18 (`[17]`), base fee per gas in wei at column 19 (`[18]`; blank or absent before the London fork, and then nothing is burned).
- Transactions CSV: block number at column 4 (`[3]`), transaction index at column 5 (`[4]`), sender at column 6 (`[5]`), recipient at column 7 (`[6]`, blank for contract creation), value in wei at column 8 (`[7]`), input data at column 11 (`[10]`; `0x` for a plain transfer, anything else is a contract call).

Imports reject malformed rows and duplicate block numbers, and a block whose gas used exceeds its gas limit. Parsing stops at 64 columns, 25,000 block rows, or 100,000 transaction rows with an actionable error. A value is a whole number of wei, written plainly or in scientific notation (`5.77E+17`, as spreadsheets save it); scientific notation keeps only a few digits, so those values are marked approximate. Transactions outside the imported block range are excluded. Use the bundled CSV links in the import dialog as schema examples.

Large views stay bounded: the timeline renders at most 400 cells, each spark chart renders at most 240 sampled points, transaction tables page at 50 rows. All imported blocks and matching transactions remain indexed for search.

Dataset files live in the repo root: `ethereumP1data.csv`, `ethereumtransactions1.csv`.

Port override: copy `.env.example` to `.env` and set `UI_PORT`. Static deploy: `vercel.json` publishes `web/out/`.
