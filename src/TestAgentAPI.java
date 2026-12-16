import static org.junit.jupiter.api.Assertions.*;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class TestAgentAPI {

    private static ArrayList<Blocks> blocks;

    @BeforeAll
    static void setUp() throws FileNotFoundException, IOException {
        Blocks.resetState();
        Blocks.readFile("ethereumP1data.csv");
        Blocks.sortBlocksByNumber();
        blocks = Blocks.getBlocks();
    }

    @Test
    void testOverviewReturnsStructuredData() {
        Map<String, Object> overview = AgentAPI.overview(blocks, 5);
        assertNotNull(overview);
        assertFalse(overview.containsKey("error"));
        assertEquals(100, overview.get("blocks_loaded"));
        assertTrue((int) overview.get("unique_miners") > 0);
        assertTrue((long) overview.get("total_transactions_metadata") > 0);
        assertEquals(2735, overview.get("parsed_transactions"));
        assertNotNull(overview.get("top_miners"));
        assertNotNull(overview.get("concentration_risk"));
        assertFalse(overview.containsKey("cost_outliers"));
    }

    @Test
    void testOverviewEthFiguresAreOnesEthereumDefines() {
        Map<String, Object> overview = AgentAPI.overview(blocks, 5);
        // Base fee x gas used over all 100 blocks: 59.221089108421466635 ETH, recomputed with Python integers.
        assertEquals(59.221089108421466635, (double) overview.get("burned_eth"), 1e-12);
        // gas used 1,588,014,827 of 3,001,024,051
        assertEquals(1_588_014_827.0 / 3_001_024_051.0, (double) overview.get("gas_used_ratio"), 1e-15);
        // The ETH the 2,735 exported transactions move, as the export wrote it; 1,001 of those values are rounded.
        assertEquals(6837.111934570942113644, (double) overview.get("value_eth"), 1e-9);
        assertEquals(1001, overview.get("value_rounded_transactions"));
        assertFalse(overview.containsKey("total_cost_eth"));
        assertFalse(overview.containsKey("avg_cost_per_tx_eth"));
    }

    @Test
    void testOverviewWithNullReturnsError() {
        Map<String, Object> result = AgentAPI.overview(null, 5);
        assertEquals("no_data", result.get("error"));
    }

    @Test
    void testBlockDetailReturnsStructuredData() {
        Map<String, Object> detail = AgentAPI.blockDetail(blocks, 15049308);
        assertNotNull(detail);
        assertFalse(detail.containsKey("error"));
        assertEquals(15049308, detail.get("block_number"));
        assertNotNull(detail.get("miner"));
        assertNotNull(detail.get("timestamp"));
        assertFalse(detail.containsKey("avg_cost_eth"));
    }

    @Test
    void testBlockDetailBurnAndValue() {
        Map<String, Object> detail = AgentAPI.blockDetail(blocks, 15049311);
        assertEquals(46.89573743, (double) detail.get("base_fee_gwei"), 1e-12);
        assertEquals(0.132151953599052850, (double) detail.get("burned_eth"), 1e-15);
        assertEquals(5.2621, (double) detail.get("value_eth"), 1e-12);

        // A block whose transactions were not exported has no value figure, rather than a false zero.
        Map<String, Object> unparsed = AgentAPI.blockDetail(blocks, 15049349);
        assertEquals(0, unparsed.get("parsed_transaction_count"));
        assertFalse(unparsed.containsKey("value_eth"));
        assertNotNull(unparsed.get("burned_eth"));
    }

    @Test
    void testBlockDetailNotFoundReturnsError() {
        Map<String, Object> detail = AgentAPI.blockDetail(blocks, 99999999);
        assertEquals("block_not_found", detail.get("error"));
    }

    @Test
    void testAddressIntelValidAddress() {
        // Get a known address from the first block's transactions
        ArrayList<Transaction> txs = blocks.get(0).getTransactions();
        if (!txs.isEmpty()) {
            String testAddr = txs.get(0).getFromAddress();
            Map<String, Object> intel = AgentAPI.addressIntel(blocks, testAddr, 5);
            assertNotNull(intel);
            assertFalse(intel.containsKey("error"));
            assertTrue((int) intel.get("total_interactions") > 0);
            assertNotNull(intel.get("behavior_class"));
        }
    }

    @Test
    void testAddressFlowsAreEthMovedNotFeeCeilings() {
        // 0x3cd7...9699 sent 1,325.73044 ETH across the sample, recomputed from the CSV with Python.
        Map<String, Object> sender = AgentAPI.addressIntel(blocks, "0x3cd751e6b0078be393132286c442345e5dc49699", 5);
        assertEquals(1325.73044, (double) sender.get("outbound_eth"), 1e-9);
        // The largest transfer in the sample, 2,400 ETH in block 15049309.
        Map<String, Object> receiver = AgentAPI.addressIntel(blocks, "0x9155a0adf43fb8827ab8c1c2fa85ad7635e2e300", 5);
        assertEquals(2400.0, (double) receiver.get("inbound_eth"), 1e-9);
        assertEquals(2400.0, (double) receiver.get("net_flow_eth"), 1e-9);
    }

    @Test
    void testAddressIntelInvalidFormat() {
        Map<String, Object> result = AgentAPI.addressIntel(blocks, "bad_address", 5);
        assertEquals("invalid_address_format", result.get("error"));
        Map<String, Object> nonHexResult = AgentAPI.addressIntel(blocks, "0x" + "z".repeat(40), 5);
        assertEquals("invalid_address_format", nonHexResult.get("error"));
    }

    @Test
    void testMinerAnalysis() {
        Map<String, Object> miners = AgentAPI.minerAnalysis(blocks, 5);
        assertFalse(miners.containsKey("error"));
        assertTrue((int) miners.get("unique_miners") > 0);
        assertNotNull(miners.get("hhi_index"));
        assertNotNull(miners.get("hhi_level"));
    }

    @Test
    void testDetectAnomalies() {
        Map<String, Object> anomalies = AgentAPI.detectAnomalies(blocks, 1.5);
        assertFalse(anomalies.containsKey("error"));
        assertEquals(1.5, anomalies.get("z_threshold"));
        assertNotNull(anomalies.get("burn_anomalies"));
        assertNotNull(anomalies.get("volume_anomalies"));
        assertEquals(RobustStats.METHOD, anomalies.get("method"));
    }

    @Test
    void testDetectAnomaliesDefaultsToTheRobustCutOff() {
        Map<String, Object> anomalies = AgentAPI.detectAnomalies(blocks, RobustStats.DEFAULT_THRESHOLD);
        assertEquals(3.5, anomalies.get("z_threshold"));
        assertNotNull(anomalies.get("burn_median_eth"));
        assertNotNull(anomalies.get("volume_median"));
    }

    @Test
    void testAgentSnapshotReturnsOneCallContext() {
        Map<String, Object> snapshot = AgentAPI.agentSnapshot(blocks);
        assertEquals("ethereum-block-explorer.agent-snapshot.v1", snapshot.get("schema"));
        assertEquals("ready", snapshot.get("status"));
        assertTrue(snapshot.containsKey("overview"));
        assertTrue(snapshot.containsKey("network"));
        assertTrue(snapshot.containsKey("anomalies"));

        @SuppressWarnings("unchecked")
        Map<String, Object> dataContract = (Map<String, Object>) snapshot.get("data_contract");
        assertEquals(Blocks.DEFAULT_BLOCKS_FILE, dataContract.get("blocks_file"));
        assertEquals(Blocks.DEFAULT_TRANSACTIONS_FILE, dataContract.get("transactions_file"));

        @SuppressWarnings("unchecked")
        List<String> nextActions = (List<String>) snapshot.get("recommended_next_actions");
        assertFalse(nextActions.isEmpty());
    }

    @Test
    void testAnomaliesMatchTheSharedParityFile() throws IOException {
        // The browser engine checks its own scores against the same file
        // (scripts/dataset_import_contract.test.ts), so the two engines cannot drift apart.
        String expected = Files.readString(Path.of("scripts/anomaly_parity.json"), StandardCharsets.UTF_8);
        String actual = JsonWriter.toJson(AgentAPI.detectAnomalies(blocks, RobustStats.DEFAULT_THRESHOLD));
        assertEquals(expected.strip(), actual.strip());
    }
}
