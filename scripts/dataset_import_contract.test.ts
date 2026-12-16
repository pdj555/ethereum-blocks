import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import test from "node:test";

import {
  createDatasetFromCsv,
  DatasetImportError,
  MAX_BLOCK_RECORDS,
  MAX_CSV_COLUMNS,
  MAX_TRANSACTION_RECORDS
} from "../web/lib/dataset-import-core";
import { ANOMALY_THRESHOLD, modifiedZ } from "../web/lib/anomalies";
import { buildDataset, parseBlocksToViews } from "../web/lib/dataset";
import { parseCsvRecords } from "../web/lib/parser";
import { downsampleSeries, MAX_SPARKLINE_POINTS } from "../web/lib/series";
import type { TransactionRecord } from "../web/lib/types";

const miner = "0x1111111111111111111111111111111111111111";
const sender = "0x2222222222222222222222222222222222222222";

function blockRow(number = 900000, { gasUsed = "15000000", baseFee = "10000000000" } = {}): string {
  const fields = Array(19).fill("");
  fields[0] = String(number);
  fields[9] = miner;
  fields[14] = "30000000";
  fields[15] = gasUsed;
  fields[16] = "1700000000";
  fields[17] = "1";
  fields[18] = baseFee;
  return fields.join(",");
}

function transactionRow({
  blockNumber = 900000,
  index = 0,
  value = "0",
  to = "",
  input = "0x"
}: {
  blockNumber?: number;
  index?: number;
  value?: string;
  to?: string;
  input?: string;
} = {}): string {
  return [
    "0xhash",
    "21000",
    "0xblockhash",
    String(blockNumber),
    String(index),
    sender,
    to,
    value,
    "21000",
    "1000000000",
    input
  ].join(",");
}

function transaction(overrides: Partial<TransactionRecord> = {}): TransactionRecord {
  return {
    blockNumber: 900000,
    index: 0,
    from: sender,
    to: "contract_creation",
    contractCreation: true,
    kind: "create",
    valueWei: BigInt(0),
    valueEth: 0,
    valueRounded: false,
    ...overrides
  };
}

const block = {
  number: 900000,
  miner,
  timestamp: 1700000000,
  transactionCountMetadata: 1,
  gasLimit: 30000000,
  gasUsed: 15000000,
  baseFeePerGas: 10000000000
};

test("CSV grammar preserves delimiter-only and quoted-empty records", () => {
  assert.deepEqual(parseCsvRecords(",,,,,,,,,\n\"\"\n\n"), [
    Array(10).fill(""),
    [""]
  ]);
});

test("CSV parsing aborts before allocating excess columns or records", () => {
  assert.throws(
    () => parseCsvRecords("a,b,c", { maxColumns: 2, maxRecords: 10 }),
    /row 1 exceeds the 2-column limit/
  );
  assert.throws(
    () => parseCsvRecords("a\nb\nc", { maxColumns: 2, maxRecords: 2 }),
    /exceeds the 2-record limit/
  );
  assert.equal(MAX_CSV_COLUMNS, 64);
  assert.equal(MAX_BLOCK_RECORDS, 25_000);
  assert.equal(MAX_TRANSACTION_RECORDS, 100_000);
});

test("import conversion uses the streaming record visitor without reparsing typed rows", () => {
  const source = readFileSync(resolve(process.cwd(), "web/lib/dataset-import-core.ts"), "utf8");
  assert.match(source, /return visitCsvRecords\(csvText, onRecord/);
  assert.doesNotMatch(source, /\bparseCsvRecords\(/);
  assert.doesNotMatch(source, /\bparseBlocks\(/);
  assert.doesNotMatch(source, /\bparseTransactions\(/);
});

test("block imports stop at the operational record cap", () => {
  const oversizedBlocks = Array.from(
    { length: MAX_BLOCK_RECORDS + 1 },
    (_, index) => blockRow(index + 1)
  ).join("\n");
  assert.throws(
    () => createDatasetFromCsv(oversizedBlocks, transactionRow({ blockNumber: 1 })),
    (error: unknown) =>
      error instanceof DatasetImportError &&
      error.message ===
        "Blocks CSV has more than 25,000 rows. Export a smaller slice and try again."
  );
});

test("transaction imports stop at the operational record cap", () => {
  const unmatchedRow = transactionRow({ blockNumber: 999999 });
  const oversizedTransactions = Array(MAX_TRANSACTION_RECORDS + 1).fill(unmatchedRow).join("\n");
  assert.throws(
    () => createDatasetFromCsv(blockRow(), oversizedTransactions),
    (error: unknown) =>
      error instanceof DatasetImportError &&
      error.message ===
        "Transactions CSV has more than 100,000 rows. Export a smaller slice and try again."
  );
});

test("nonmatching transactions produce a valid empty-network dataset", () => {
  const dataset = createDatasetFromCsv(blockRow(), transactionRow({ blockNumber: 999999 }));
  assert.equal(dataset.overview.parsedTransactions, 0);
  assert.equal(dataset.heaviestSender, null);
  assert.equal(dataset.heaviestReceiver, null);
  assert.equal(dataset.largestTransaction, null);
});

test("an empty transaction file remains actionable", () => {
  assert.throws(
    () => createDatasetFromCsv(blockRow(), ""),
    (error: unknown) =>
      error instanceof DatasetImportError &&
      error.message === "Transactions CSV is empty. Choose a transaction export and try again."
  );
});

test("a block burns its base fee times the gas it used, to the wei", () => {
  const dataset = createDatasetFromCsv(blockRow(), transactionRow());
  // 15,000,000 gas x 10 gwei = 0.15 ETH.
  assert.equal(dataset.overview.burnedEth, 0.15);
  assert.equal(dataset.overview.gasUsedRatio, 0.5);
  assert.equal(dataset.blockMap.get(900000)?.burnedEth, 0.15);
});

test("a block from before London burns nothing", () => {
  const dataset = createDatasetFromCsv(blockRow(900000, { baseFee: "" }), transactionRow());
  assert.equal(dataset.overview.burnedEth, null);
  assert.equal(dataset.blockMap.get(900000)?.burnedEth, null);
});

for (const [label, row, message] of [
  ["gas used above the gas limit", blockRow(900000, { gasUsed: "30000001" }), /uses more gas than its gas limit/],
  ["a fractional gas count", blockRow(900000, { gasUsed: "1.5" }), /invalid gas limit or gas used/],
  ["a negative base fee", blockRow(900000, { baseFee: "-1" }), /invalid base fee/]
] as const) {
  test(`rejects a block with ${label}`, () => {
    assert.throws(
      () => createDatasetFromCsv(row, transactionRow()),
      (error: unknown) => error instanceof DatasetImportError && message.test(error.message)
    );
  });
}

for (const value of ["1.5", "0x10", "-1", "1e-1", "1".repeat(79), "NaN"]) {
  test(`rejects a transaction value of ${value.length > 12 ? "79 digits" : value}`, () => {
    assert.throws(
      () => createDatasetFromCsv(blockRow(), transactionRow({ value })),
      (error: unknown) =>
        error instanceof DatasetImportError && /invalid value: it must be a whole number of wei/.test(error.message)
    );
  });
}

test("transaction values sum exactly, past the precision of a double", () => {
  // 2^53 + 1 wei twice: a Number sum would lose the odd wei.
  const value = "9007199254740993";
  const rows = [transactionRow({ value, to: sender }), transactionRow({ value, to: sender, index: 1 })];
  const dataset = createDatasetFromCsv(blockRow(), rows.join("\n"));
  assert.equal(dataset.overview.valueRoundedTransactions, 0);
  assert.equal(dataset.overview.valueEth, 0.018014398509481986);
});

test("a value written in scientific notation counts, flagged as rounded", () => {
  const receiver = "0x3333333333333333333333333333333333333333";
  const rows = [
    transactionRow({ value: "2.40E+21", to: receiver }),
    transactionRow({ value: "1000000000000000000", to: sender, index: 1 })
  ];
  const dataset = createDatasetFromCsv(blockRow(), rows.join("\n"));
  assert.equal(dataset.overview.valueEth, 2401);
  assert.equal(dataset.overview.valueRoundedTransactions, 1);
  assert.equal(dataset.largestTransaction?.valueRounded, true);
  // Only the direction a rounded value moved in is approximate.
  const profile = dataset.addressMap.get(sender)!;
  assert.equal(profile.outboundRounded, true);
  assert.equal(profile.inboundRounded, false);
  assert.equal(dataset.addressMap.get(receiver)?.inboundRounded, true);
  assert.equal(dataset.addressMap.get(receiver)?.outboundRounded, false);
});

test("transactions are typed by recipient and input data", () => {
  const rows = [
    transactionRow({ to: sender, input: "0x", index: 0 }),
    transactionRow({ to: sender, input: "0xa9059cbb", index: 1 }),
    transactionRow({ to: "", input: "0x6080", index: 2 })
  ];
  const dataset = createDatasetFromCsv(blockRow(), rows.join("\n"));
  assert.deepEqual(
    dataset.blockMap.get(900000)?.transactions.map((tx) => tx.kind),
    ["transfer", "call", "create"]
  );
});

test("zero-value activity names no heaviest sender, receiver, or largest transaction", () => {
  const dataset = buildDataset(parseBlocksToViews([block]), [transaction()]);
  assert.equal(dataset.heaviestSender, null);
  assert.equal(dataset.heaviestReceiver, null);
  assert.equal(dataset.largestTransaction, null);
});

test("contract creations move value out but credit no receiver", () => {
  const valueWei = BigInt("1000000000000000000");
  const dataset = buildDataset(parseBlocksToViews([block]), [transaction({ valueWei, valueEth: 1 })]);
  assert.equal(dataset.heaviestSender?.address, sender);
  assert.equal(dataset.heaviestSender?.outboundEth, 1);
  assert.equal(dataset.heaviestReceiver, null);
});

test("the bundled sample matches figures computed independently from the CSV", () => {
  const read = (name: string) => readFileSync(resolve(process.cwd(), name), "utf8");
  const dataset = createDatasetFromCsv(read("ethereumP1data.csv"), read("ethereumtransactions1.csv"));
  const { overview } = dataset;
  // Sum over 100 blocks of base fee x gas used: 59,221,089,108,421,466,635 wei.
  assert.equal(overview.burnedEth, 59.221089108421466635);
  assert.equal(overview.gasUsedRatio, 1588014827 / 3001024051);
  assert.equal(overview.valueEth, 6837.111934570942113644);
  assert.equal(overview.valueRoundedTransactions, 1001);

  const sample = dataset.blockMap.get(15049311)!;
  assert.equal(sample.burnedEth, 0.13215195359905285);
  assert.equal(sample.valueEth, 5.2621);

  const kinds = { transfer: 0, call: 0, create: 0 };
  dataset.blockMap.forEach((view) => view.transactions.forEach((tx) => (kinds[tx.kind] += 1)));
  assert.deepEqual(kinds, { transfer: 806, call: 1925, create: 4 });

  assert.equal(dataset.largestTransaction?.valueEth, 2400);
  assert.equal(dataset.largestTransaction?.blockNumber, 15049309);
  assert.equal(dataset.heaviestReceiver?.address, "0x9155a0adf43fb8827ab8c1c2fa85ad7635e2e300");
  assert.equal(dataset.heaviestSender?.address, "0x25eaff5b179f209cf186b1cdcbfa463a69df4c45");
});

test("chart series are downsampled to a fixed display bound with endpoints", () => {
  const values = Array.from({ length: 10_000 }, (_, index) => index);
  const blockNumbers = values.map((index) => 900000 + index);
  const sampled = downsampleSeries(values, blockNumbers);
  assert.equal(sampled.values.length, MAX_SPARKLINE_POINTS);
  assert.equal(sampled.blockNumbers.length, MAX_SPARKLINE_POINTS);
  assert.equal(sampled.values[0], 0);
  assert.equal(sampled.values.at(-1), 9_999);
  assert.equal(sampled.blockNumbers.at(-1), 909_999);
});

test("browser anomaly scores match the CLI on the bundled sample", () => {
  const read = (name: string) => readFileSync(resolve(process.cwd(), name), "utf8");
  const dataset = createDatasetFromCsv(read("ethereumP1data.csv"), read("ethereumtransactions1.csv"));
  const cli = JSON.parse(read("scripts/anomaly_parity.json"));
  const report = dataset.anomalies;
  // The sample repeats three transaction rows; the CLI counts 2,735 transactions.
  assert.equal(dataset.overview.parsedTransactions, 2735);

  assert.equal(report.threshold, cli.z_threshold);
  assert.equal(ANOMALY_THRESHOLD, cli.z_threshold);
  const close = (actual: number | null, expected: number) =>
    assert.ok(actual !== null && Math.abs(actual - expected) <= 1e-9 * Math.max(1, Math.abs(expected)));
  close(report.burnMedianEth, cli.burn_median_eth);
  close(report.burnScaleEth, cli.burn_scale_eth);
  close(report.volumeMedian, cli.volume_median);
  close(report.volumeScale, cli.volume_scale);
  for (const [mine, theirs] of [
    [report.burn, cli.burn_anomalies],
    [report.volume, cli.volume_anomalies]
  ] as const) {
    assert.deepEqual(
      mine.map((item) => item.blockNumber),
      theirs.map((item: { block: number }) => item.block)
    );
    mine.forEach((item, index) => close(item.zScore, theirs[index].z_score));
  }
});

test("modified z-score falls back to the mean absolute deviation when most values tie", () => {
  // MAD is 0 here; 1.253314 * mean absolute deviation (0.4) is the scale.
  const scores = modifiedZ([1, 1, 1, 1, 3]);
  assert.ok(Math.abs(scores[4] - 2 / (1.253314 * 0.4)) < 1e-12);
  assert.deepEqual(modifiedZ([5, 5, 5]), [0, 0, 0]);
});

test("a repeated transaction row counts once", () => {
  const row = transactionRow();
  const dataset = createDatasetFromCsv(blockRow(), `${row}\n${row}`);
  assert.equal(dataset.overview.parsedTransactions, 1);
});
