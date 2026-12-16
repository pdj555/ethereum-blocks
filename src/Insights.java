import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Plain-text views of the loaded blocks: the dashboard, the address profile, and the
 * Markdown report. Every ETH figure is one Ethereum defines: value moved, or base fee burned.
 */
public final class Insights {
    private Insights() {}

    public static void printDashboard(ArrayList<Blocks> blocks, int topN) {
        if (blocks == null || blocks.isEmpty()) {
            System.out.println("No block data loaded.");
            return;
        }

        Map<String, Object> overview = AgentAPI.overview(blocks, topN);
        Map<String, Integer> minerFrequency = new HashMap<>();
        for (Blocks block : blocks) {
            minerFrequency.merge(block.getMiner(), 1, Integer::sum);
        }

        System.out.println("\n========== ETHEREUM DASHBOARD ==========");
        System.out.println("Blocks loaded: " + overview.get("blocks_loaded"));
        System.out.println("Unique miners: " + overview.get("unique_miners"));
        System.out.println("Total transactions: " + overview.get("total_transactions_metadata"));
        System.out.printf(Locale.ROOT, "Avg transactions / block: %.2f\n", (double) overview.get("avg_tx_per_block"));
        System.out.printf(Locale.ROOT, "Gas used: %.2f%% of the gas limit\n", 100 * (double) overview.get("gas_used_ratio"));
        System.out.println("Burned (base fee x gas used): " + ethOrNone(overview.get("burned_eth")));
        System.out.println(valueLine(overview));

        printTopMiners(minerFrequency, topN);
        printTopBlocksByTransactionCount(blocks, topN);
        System.out.println("\nTop blocks by ETH burned:");
        System.out.print(topBurnBlocks(blocks, topN, "%d. Block %d  (%.8f ETH)\n"));
        System.out.println("\nBurn outlier blocks (modified z-score >= " + RobustStats.DEFAULT_THRESHOLD + "):");
        System.out.print(burnOutliers(blocks, topN, "(none)\n"));
        System.out.println("========================================\n");
    }

    public static void printAddressIntel(ArrayList<Blocks> blocks, String address, int topN) {
        System.out.println(buildAddressIntel(blocks, address, topN));
    }

    public static String buildAddressIntel(ArrayList<Blocks> blocks, String rawAddress, int topN) {
        if (blocks == null || blocks.isEmpty()) {
            return "No block data loaded.";
        }
        if (rawAddress == null || rawAddress.trim().isEmpty()) {
            return "Address is required. Enter a 42-character Ethereum address such as 0x58a5b1a1c67e984247a0c78f2875b0f9c781b64f.";
        }

        String address = rawAddress.trim().toLowerCase(Locale.ROOT);
        if (!EthereumAddressValidator.isValid(address)) {
            return "Invalid Ethereum address. Use 0x followed by 40 hex characters, for example 0x58a5b1a1c67e984247a0c78f2875b0f9c781b64f.";
        }

        int inboundCount = 0;
        int outboundCount = 0;
        BigInteger inboundWei = BigInteger.ZERO;
        BigInteger outboundWei = BigInteger.ZERO;
        boolean rounded = false;
        int firstBlock = Integer.MAX_VALUE;
        int lastBlock = Integer.MIN_VALUE;
        Map<String, Integer> counterparties = new HashMap<>();
        Map<Integer, Integer> activityByBlock = new HashMap<>();

        for (Blocks block : blocks) {
            for (Transaction tx : block.getTransactions()) {
                String from = tx.getFromAddress().toLowerCase(Locale.ROOT);
                String to = tx.getToAddress().toLowerCase(Locale.ROOT);
                boolean isOutbound = from.equals(address);
                boolean isInbound = to.equals(address);

                if (!isInbound && !isOutbound) {
                    continue;
                }

                firstBlock = Math.min(firstBlock, block.getNumber());
                lastBlock = Math.max(lastBlock, block.getNumber());
                activityByBlock.put(block.getNumber(), activityByBlock.getOrDefault(block.getNumber(), 0) + 1);

                rounded |= tx.isValueRounded();
                if (isOutbound) {
                    outboundCount++;
                    outboundWei = outboundWei.add(tx.getValueWei());
                    counterparties.put(to, counterparties.getOrDefault(to, 0) + 1);
                }
                if (isInbound) {
                    inboundCount++;
                    inboundWei = inboundWei.add(tx.getValueWei());
                    counterparties.put(from, counterparties.getOrDefault(from, 0) + 1);
                }
            }
        }

        int totalTouches = inboundCount + outboundCount;
        if (totalTouches == 0) {
            return "No transactions found for address " + address + " in loaded blocks.";
        }

        List<Map.Entry<String, Integer>> topCounterparties = counterparties.entrySet()
            .stream()
            .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
            .limit(topN)
            .collect(Collectors.toList());

        List<Map.Entry<Integer, Integer>> busiestBlocks = activityByBlock.entrySet()
            .stream()
            .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
            .limit(topN)
            .collect(Collectors.toList());

        StringBuilder out = new StringBuilder();
        out.append("\n========== ADDRESS INTEL ==========");
        out.append("\nAddress: ").append(address);
        out.append("\nTouches (in + out): ").append(totalTouches);
        out.append("\nInbound tx: ").append(inboundCount)
            .append(String.format(Locale.ROOT, " (%.8f ETH received)", Wei.toEth(inboundWei)));
        out.append("\nOutbound tx: ").append(outboundCount)
            .append(String.format(Locale.ROOT, " (%.8f ETH sent)", Wei.toEth(outboundWei)));
        out.append("\nNet flow (in - out): ").append(String.format(Locale.ROOT, "%.8f ETH", Wei.toEth(inboundWei.subtract(outboundWei))));
        if (rounded) {
            out.append("\nApproximate: the export rounded some of these values.");
        }
        out.append("\nActive range: block ").append(firstBlock).append(" -> ").append(lastBlock);

        out.append("\n\nTop counterparties:");
        for (int i = 0; i < topCounterparties.size(); i++) {
            Map.Entry<String, Integer> cp = topCounterparties.get(i);
            out.append("\n").append(i + 1).append(". ").append(cp.getKey()).append(" (").append(cp.getValue()).append(" interactions)");
        }

        out.append("\n\nBusiest blocks:");
        for (int i = 0; i < busiestBlocks.size(); i++) {
            Map.Entry<Integer, Integer> hit = busiestBlocks.get(i);
            out.append("\n").append(i + 1).append(". Block ").append(hit.getKey()).append(" (").append(hit.getValue()).append(" tx)");
        }

        out.append("\n===================================\n");
        return out.toString();
    }

    public static String buildReport(ArrayList<Blocks> blocks, int topN) {
        if (blocks == null || blocks.isEmpty()) {
            return "# Ethereum Report\n\nNo block data loaded.\n";
        }

        Map<String, Object> overview = AgentAPI.overview(blocks, topN);
        Map<String, Integer> minerFrequency = new HashMap<>();
        Set<String> uniqueAddresses = new LinkedHashSet<>();

        for (Blocks block : blocks) {
            minerFrequency.merge(block.getMiner(), 1, Integer::sum);
            for (Transaction tx : block.getTransactions()) {
                uniqueAddresses.add(tx.getFromAddress());
                uniqueAddresses.add(tx.getToAddress());
            }
        }

        StringBuilder out = new StringBuilder();
        out.append("# Ethereum Blocks: Lean Report\n\n");
        out.append("## Core KPIs\n");
        out.append("- Blocks loaded: ").append(overview.get("blocks_loaded")).append("\n");
        out.append("- Unique miners: ").append(overview.get("unique_miners")).append("\n");
        out.append("- Total transactions (metadata): ").append(overview.get("total_transactions_metadata")).append("\n");
        out.append(String.format(Locale.ROOT, "- Avg transactions / block: %.2f\n", (double) overview.get("avg_tx_per_block")));
        out.append(String.format(Locale.ROOT, "- Gas used: %.2f%% of the gas limit\n", 100 * (double) overview.get("gas_used_ratio")));
        out.append("- Burned (base fee x gas used): ").append(ethOrNone(overview.get("burned_eth"))).append("\n");
        out.append("- ").append(valueLine(overview)).append("\n");
        out.append("- Unique addresses seen in loaded transactions: ").append(uniqueAddresses.size()).append("\n\n");

        out.append("## Top Miners\n");
        appendTopMiners(out, minerFrequency, topN);
        out.append("\n## Blocks That Burned the Most ETH\n");
        out.append(topBurnBlocks(blocks, topN, "%d. Block %d (%.8f ETH)\n"));
        out.append("\n## Burn Outliers (modified z-score >= ").append(RobustStats.DEFAULT_THRESHOLD).append(")\n");
        out.append(burnOutliers(blocks, topN, "- none\n"));
        out.append("\n");

        // Network analysis summary
        Map<String, Object> network = NetworkAnalyzer.analyzeNetwork(blocks, topN);
        out.append("## Network Analysis\n");
        out.append("- Total addresses in graph: ").append(network.getOrDefault("total_addresses", "N/A")).append("\n");
        out.append("- Unique edges: ").append(network.getOrDefault("total_unique_edges", "N/A")).append("\n");
        out.append(String.format(Locale.ROOT, "- Graph density: %.6f\n", ((Number) network.getOrDefault("graph_density", 0.0)).doubleValue()));

        @SuppressWarnings("unchecked")
        Map<String, Object> flowConc = (Map<String, Object>) network.get("flow_concentration");
        if (flowConc != null) {
            out.append(String.format(Locale.ROOT, "- Top-%d share of ETH moved: %.2f%%\n", topN, ((Number) flowConc.getOrDefault("top_share", 0.0)).doubleValue() * 100));
            out.append(String.format(Locale.ROOT, "- Gini coefficient: %.4f\n", ((Number) flowConc.getOrDefault("gini_coefficient", 0.0)).doubleValue()));
        }

        return out.toString();
    }

    private static String ethOrNone(Object eth) {
        return eth == null ? "n/a (no base fee in these blocks)" : String.format(Locale.ROOT, "%.8f ETH", (double) eth);
    }

    private static String valueLine(Map<String, Object> overview) {
        int rounded = (int) overview.get("value_rounded_transactions");
        String line = String.format(Locale.ROOT, "Value moved by %d exported transactions: %.8f ETH",
            (int) overview.get("parsed_transactions"), (double) overview.get("value_eth"));
        return rounded == 0 ? line : line + " (approximate: the export rounded " + rounded + " values)";
    }

    /** Blocks with a base fee, most ETH burned first. */
    private static String topBurnBlocks(ArrayList<Blocks> blocks, int topN, String format) {
        List<Blocks> burning = blocks.stream()
            .filter(block -> block.burnedWei() != null)
            .sorted((a, b) -> b.burnedWei().compareTo(a.burnedWei()))
            .limit(topN)
            .collect(Collectors.toList());
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < burning.size(); i++) {
            Blocks block = burning.get(i);
            out.append(String.format(Locale.ROOT, format, i + 1, block.getNumber(), Wei.toEth(block.burnedWei())));
        }
        return out.toString();
    }

    /** The burn anomalies `anomalies` reports, at its default threshold. */
    @SuppressWarnings("unchecked")
    private static String burnOutliers(ArrayList<Blocks> blocks, int topN, String none) {
        List<Map<String, Object>> flagged = (List<Map<String, Object>>) AgentAPI
            .detectAnomalies(blocks, RobustStats.DEFAULT_THRESHOLD)
            .get("burn_anomalies");
        if (flagged.isEmpty()) {
            return none;
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < Math.min(topN, flagged.size()); i++) {
            Map<String, Object> item = flagged.get(i);
            out.append(String.format(Locale.ROOT, "%d. Block %d (%.8f ETH burned, %s, z %.2f)\n",
                i + 1, (int) item.get("block"), (double) item.get("burned_eth"), item.get("direction"), (double) item.get("z_score")));
        }
        return out.toString();
    }

    private static void printTopMiners(Map<String, Integer> minerFrequency, int topN) {
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(minerFrequency.entrySet());
        sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));

        System.out.println("\nTop miners by block production:");
        for (int i = 0; i < Math.min(topN, sorted.size()); i++) {
            Map.Entry<String, Integer> entry = sorted.get(i);
            System.out.println((i + 1) + ". " + entry.getKey() + "  (" + entry.getValue() + " blocks)");
        }
    }

    private static void printTopBlocksByTransactionCount(ArrayList<Blocks> blocks, int topN) {
        ArrayList<Blocks> sorted = new ArrayList<>(blocks);
        sorted.sort((a, b) -> Integer.compare(b.getTransactionCount(), a.getTransactionCount()));

        System.out.println("\nTop blocks by transaction volume:");
        for (int i = 0; i < Math.min(topN, sorted.size()); i++) {
            Blocks block = sorted.get(i);
            System.out.println((i + 1) + ". Block " + block.getNumber() + "  (" + block.getTransactionCount() + " tx)");
        }
    }

    private static void appendTopMiners(StringBuilder out, Map<String, Integer> minerFrequency, int topN) {
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(minerFrequency.entrySet());
        sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        for (int i = 0; i < Math.min(topN, sorted.size()); i++) {
            Map.Entry<String, Integer> entry = sorted.get(i);
            out.append(i + 1).append(". ").append(entry.getKey()).append(" (blocks: ").append(entry.getValue()).append(")\n");
        }
    }
}
