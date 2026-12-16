import type { AnomalyReport } from "./anomalies";

export type BlockRecord = {
  number: number;
  miner: string;
  timestamp: number;
  transactionCountMetadata: number;
  gasLimit: number;
  gasUsed: number;
  /** Wei per gas; null before the London fork, when blocks burned nothing. */
  baseFeePerGas: number | null;
};

/** A plain transfer sends ETH and no data; a call carries input data; a creation has no recipient. */
export type TransactionKind = "transfer" | "call" | "create";

export type TransactionRecord = {
  blockNumber: number;
  index: number;
  from: string;
  to: string;
  contractCreation: boolean;
  kind: TransactionKind;
  /** ETH moved from sender to recipient, in wei. Gas fees are not part of it. */
  valueWei: bigint;
  valueEth: number;
  /** The export wrote the value in scientific notation, so only a few digits survive. */
  valueRounded: boolean;
};

export type BlockView = BlockRecord & {
  displayTimestamp: string;
  /** Base fee x gas used, from the block's own row; null before London. */
  burnedEth: number | null;
  parsedTransactionCount: number;
  /** ETH moved by the block's parsed transactions; meaningful only when there are some. */
  valueEth: number;
  valueRounded: boolean;
  uniqueSenders: number;
  uniqueReceivers: number;
  topSenders: Array<{ address: string; count: number }>;
  topReceivers: Array<{ address: string; count: number }>;
  transactions: TransactionRecord[];
};

export type AddressProfile = {
  address: string;
  inboundCount: number;
  outboundCount: number;
  inboundEth: number;
  outboundEth: number;
  /** At least one value behind the inbound or outbound total was rounded by the export. */
  inboundRounded: boolean;
  outboundRounded: boolean;
  firstBlock: number;
  lastBlock: number;
  totalInteractions: number;
  activeBlocks: number;
  uniqueCounterparties: number;
  netFlowEth: number;
  behaviorClass: string;
  topCounterparties: Array<{ address: string; count: number }>;
  busiestBlocks: Array<{ blockNumber: number; count: number }>;
};

export type Overview = {
  blocksLoaded: number;
  totalTransactionsMetadata: number;
  parsedTransactions: number;
  uniqueMiners: number;
  activeAddresses: number;
  contractCreations: number;
  blockRangeStart: number;
  blockRangeEnd: number;
  avgTransactionsPerBlock: number;
  gasUsedRatio: number;
  /** Null when no loaded block has a base fee. */
  burnedEth: number | null;
  valueEth: number;
  valueRoundedTransactions: number;
  blocksWithParsedTransactions: number;
  topMinerShare: number;
};

export type MinerEntry = {
  address: string;
  count: number;
  featuredBlock: number;
};

export type Dataset = {
  overview: Overview;
  topMiners: MinerEntry[];
  hotBlocks: BlockView[];
  activeAddresses: AddressProfile[];
  heaviestSender: AddressProfile | null;
  heaviestReceiver: AddressProfile | null;
  largestTransaction: TransactionRecord | null;
  blockMap: Map<number, BlockView>;
  addressMap: Map<string, AddressProfile>;
  txSeries: number[];
  /** ETH burned per block; 0 for a block without a base fee. */
  burnSeries: number[];
  blockNumbers: number[];
  anomalies: AnomalyReport;
};

export type SearchMode = "block" | "address";
