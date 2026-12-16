import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TestBlocks {

	private final PrintStream standardOut = System.out;
	private final PrintStream standardErr = System.err;
	private final ByteArrayOutputStream outputStreamCaptor = new ByteArrayOutputStream();
	private final ByteArrayOutputStream errorStreamCaptor = new ByteArrayOutputStream();
	
	@BeforeEach
	public void setUp() {
		System.setOut(new PrintStream(outputStreamCaptor));
		System.setErr(new PrintStream(errorStreamCaptor));
		Blocks.resetState();
	}
	
	@Test
	void testBurnIsBaseFeeTimesGasUsedToTheWei() throws FileNotFoundException, IOException {
		Blocks.readFile("ethereumP1data.csv");
		Blocks block = Blocks.getBlockByNumber(15049311);

		// 46,895,737,430 wei per gas x 2,817,995 gas, from the block's own row.
		assertEquals(46_895_737_430L, block.getBaseFeePerGas());
		assertEquals(2_817_995L, block.getGasUsed());
		assertEquals(29_999_972L, block.getGasLimit());
		assertEquals(new BigInteger("132151953599052850"), block.burnedWei());
	}

	@Test
	void testSampleBurnTotalsExactly() throws FileNotFoundException, IOException {
		BigInteger total = BigInteger.ZERO;
		for (Blocks block : Blocks.readFile("ethereumP1data.csv")) {
			total = total.add(block.burnedWei());
		}
		// Recomputed independently from the CSV with Python integers.
		assertEquals(new BigInteger("59221089108421466635"), total);
	}

	@Test
	void testBlockValueSumsWhatItsTransactionsMove() throws FileNotFoundException, IOException {
		Blocks.readFile("ethereumP1data.csv");
		Blocks block = Blocks.getBlockByNumber(15049311);
		assertEquals(39, block.getTransactions().size());
		assertEquals(new BigInteger("5262100000000000000"), block.valueWei());
	}

	@Test
	void testBlockRowsWithImpossibleGasAreSkipped() throws IOException {
		String miner = "0x1234567890abcdef1234567890abcdef12345678";
		String prefix = "15049308,h,p,n,s,l,t,st,r," + miner + ",d,td,size,extra,";
		Path tempFile = Files.createTempFile("ethereum-blocks-gas", ".csv");
		Files.write(tempFile, List.of(
			prefix + "30000000,30000001,1656575372,342,40000000000",
			prefix.replace("15049308", "15049309") + "30000000,15000000,1656575384,10,",
			prefix.replace("15049308", "15049310") + "30000000,15000000,1656575396,10"
		));

		try {
			ArrayList<Blocks> loaded = Blocks.readFile(tempFile.toString());
			assertEquals(2, loaded.size());
			assertTrue(Blocks.getLoadWarnings().stream().anyMatch((warning) -> warning.contains("Invalid gas")));
			// A block before London has no base fee, so nothing was burned.
			assertNull(loaded.get(0).getBaseFeePerGas());
			assertNull(loaded.get(0).burnedWei());
			assertNull(loaded.get(1).burnedWei());
		} finally {
			Files.deleteIfExists(tempFile);
		}
	}

	@Test
	void testUniqueMinerReportReturnsStringWithoutPrinting() throws FileNotFoundException, IOException {
		Blocks.readFile("ethereumP1data.csv");
		String report = Blocks.calUniqMiners();

		assertTrue(report.contains("Number of unique Miners:"));
		assertTrue(report.contains("Each unique Miner and its frequency:"));
		assertEquals("", outputStreamCaptor.toString().trim());
	}

	@Test
	void testTimeDiffReturnsStringWithoutPrinting() throws FileNotFoundException, IOException {
		Blocks.readFile("ethereumP1data.csv");
		Blocks.sortBlocksByNumber();
		ArrayList<Blocks> loadedBlocks = Blocks.getBlocks();

		String diff = Blocks.timeDiff(loadedBlocks.get(0), loadedBlocks.get(1));

		assertTrue(diff.contains("The difference in time between Block"));
		assertTrue(diff.contains(String.valueOf(loadedBlocks.get(0).getNumber())));
		assertEquals("", outputStreamCaptor.toString().trim());
	}

	@Test
	void testGetTransactionsEncapsulation() throws FileNotFoundException, IOException {
		Blocks.readFile("ethereumP1data.csv");
		Blocks.sortBlocksByNumber();
		ArrayList<Blocks> b = Blocks.getBlocks();
		ArrayList<Transaction> t = b.get(0).getTransactions();
		
		t.remove(0);
		
		b = Blocks.getBlocks();
		t = b.get(0).getTransactions();
		
		assertEquals(342, t.size());
		assertEquals(0, t.get(0).getIndex());
		
	}
	
	@Test
	void testConstructorAndReadTransactions() throws FileNotFoundException, IOException {
		Blocks.readFile("ethereumP1data.csv");
		Blocks.sortBlocksByNumber();
		ArrayList<Blocks> blocks = Blocks.getBlocks();
		
		int actual = blocks.get(3).getTransactions().size();
		int expected = blocks.get(3).getTransactionCount();
		assertEquals(expected, actual);
		actual = blocks.get(3).getTransactions().get(0).getIndex();
		expected = 0;
		assertEquals(expected, actual);
		actual = blocks.get(3).getTransactions().get(38).getIndex();
		expected = 38;
		assertEquals(expected, actual);
	}

	@Test
	void testContractCreationTransactionsArePreserved() throws FileNotFoundException, IOException {
		Blocks.readFile("ethereumP1data.csv");
		Blocks.sortBlocksByNumber();
		ArrayList<Blocks> blocks = Blocks.getBlocks();
		Set<Integer> contractCreationBlocks = new LinkedHashSet<>();
		int contractCreationCount = 0;

		for (Blocks block : blocks) {
			for (Transaction tx : block.getTransactions()) {
				if (tx.isContractCreation()) {
					contractCreationCount++;
					contractCreationBlocks.add(block.getNumber());
				}
			}
		}

		assertEquals(4, contractCreationCount);
		assertEquals(Set.of(15049315, 15049317, 15049318, 15049319), contractCreationBlocks);
	}

	@Test
	void testMalformedTransactionRowsAreReportedWithoutDroppingValidRows() throws IOException {
		String validFrom = "0x89abcdef0123456789abcdef0123456789abcdef";
		String validTo = "0x1234567890abcdef1234567890abcdef12345678";
		Path tempFile = Files.createTempFile("ethereumtransactions-malformed", ".csv");
		Files.write(tempFile, List.of(
			"hash1,1,parent,15049308,0," + validFrom + "," + validTo + ",0,21000,1000000000",
			"hash2,1,parent,15049308,1," + validFrom + ",bad,0,21000,1000000000"
		));

		try {
			Blocks.loadTransactionCacheForFile(tempFile.toString());
		} finally {
			Files.deleteIfExists(tempFile);
		}

		assertEquals(1, Blocks.getCachedTransactionsForBlock(15049308).size());
		assertEquals(1, Blocks.getSkippedTransactionRowCount());
		assertNotNull(Blocks.getTransactionLoadWarning());
		assertTrue(Blocks.getTransactionLoadWarning().contains("line 2"));
		assertTrue(Blocks.getLoadWarnings().contains(Blocks.getTransactionLoadWarning()));
		assertEquals("", errorStreamCaptor.toString().trim());
	}

	@Test
	void testTransactionValuesKeepEveryWeiAndFlagRounding() throws IOException {
		String validFrom = "0x89abcdef0123456789abcdef0123456789abcdef";
		String validTo = "0x1234567890abcdef1234567890abcdef12345678";
		Path tempFile = Files.createTempFile("ethereumtransactions-values", ".csv");
		Files.write(tempFile, List.of(
			"h0,1,b,15049308,0," + validFrom + "," + validTo + ",123456789012345678901",
			"h1,1,b,15049308,1," + validFrom + "," + validTo + ",5.77E+17",
			"h2,1,b,15049308,2," + validFrom + "," + validTo + ",0.5"
		));

		try {
			Blocks.loadTransactionCacheForFile(tempFile.toString());
		} finally {
			Files.deleteIfExists(tempFile);
		}

		ArrayList<Transaction> loaded = Blocks.getCachedTransactionsForBlock(15049308);
		assertEquals(2, loaded.size());
		assertEquals(new BigInteger("123456789012345678901"), loaded.get(0).getValueWei());
		assertFalse(loaded.get(0).isValueRounded());
		assertEquals(new BigInteger("577000000000000000"), loaded.get(1).getValueWei());
		assertTrue(loaded.get(1).isValueRounded());
		// Half a wei is not a value; the row is reported, not rounded into one.
		assertEquals(1, Blocks.getSkippedTransactionRowCount());
		assertTrue(Blocks.getTransactionLoadWarning().contains("line 3"));
	}

	@Test
	void testTransactionLoaderHandlesQuotedCommasBeforeIndexedColumns() throws IOException {
		String validFrom = "0x89abcdef0123456789abcdef0123456789abcdef";
		String validTo = "0x1234567890abcdef1234567890abcdef12345678";
		Path tempFile = Files.createTempFile("ethereumtransactions-quoted", ".csv");
		Files.write(tempFile, List.of(
			"hash,195893,\"parent,hash\",15049308,7," + validFrom + "," + validTo + ",0,21000,1000000000,calldata"
		));

		try {
			Blocks.loadTransactionCacheForFile(tempFile.toString());
		} finally {
			Files.deleteIfExists(tempFile);
		}

		ArrayList<Transaction> loaded = Blocks.getCachedTransactionsForBlock(15049308);
		assertEquals(1, loaded.size());
		assertEquals(7, loaded.get(0).getIndex());
		assertEquals(validFrom, loaded.get(0).getFromAddress());
		assertEquals(validTo, loaded.get(0).getToAddress());
		assertEquals(0, Blocks.getSkippedTransactionRowCount());
	}

	@Test
	void testBlockLoadWarningsAreCapturedWithoutPrinting() throws IOException {
		List<String> originalRows = Files.readAllLines(Path.of("ethereumP1data.csv"));
		Path tempFile = Files.createTempFile("ethereum-blocks-warning", ".csv");
		Files.write(tempFile, List.of(
			"broken,row",
			originalRows.get(0)
		));

		try {
			Blocks.readFile(tempFile.toString());
		} finally {
			Files.deleteIfExists(tempFile);
		}

		assertTrue(Blocks.getLoadWarnings().stream().anyMatch((warning) -> warning.contains("insufficient data")));
		assertEquals("", errorStreamCaptor.toString().trim());
	}

	@Test
	void testReadFileHandlesQuotedCommasWithoutColumnDrift() throws IOException {
		String validMiner = "0x1234567890abcdef1234567890abcdef12345678";
		Path tempFile = Files.createTempFile("ethereum-blocks-quoted", ".csv");
		Files.write(tempFile, List.of(
			"15049308,parent,uncle,nonce,sha3,logs,txroot,state,receipts," + validMiner + ",difficulty,total,size,\"extra,data with comma\",30000000,15000000,1656575372,342,40000000000"
		));

		try {
			ArrayList<Blocks> loaded = Blocks.readFile(tempFile.toString());

			assertEquals(1, loaded.size());
			assertEquals(15049308, loaded.get(0).getNumber());
			assertEquals(validMiner, loaded.get(0).getMiner());
			assertEquals(1656575372L, loaded.get(0).getTimestamp());
			assertEquals(342, loaded.get(0).getTransactionCount());
			assertEquals(new BigInteger("600000000000000000"), loaded.get(0).burnedWei());
		} finally {
			Files.deleteIfExists(tempFile);
		}
	}

	@Test
	void testReadFileFailsFastWhenTransactionDatasetIsMissing() throws IOException {
		Path transactionFile = Path.of(Blocks.DEFAULT_TRANSACTIONS_FILE);
		Path backupFile = Path.of(Blocks.DEFAULT_TRANSACTIONS_FILE + ".test-backup");
		Files.move(transactionFile, backupFile, StandardCopyOption.REPLACE_EXISTING);

		try {
			FileNotFoundException error = assertThrows(
				FileNotFoundException.class,
				() -> Blocks.readFile(Blocks.DEFAULT_BLOCKS_FILE)
			);
			assertEquals(Blocks.DEFAULT_TRANSACTIONS_FILE, error.getMessage());
		} finally {
			Blocks.resetState();
			Files.move(backupFile, transactionFile, StandardCopyOption.REPLACE_EXISTING);
		}
	}
	
	@AfterEach
	public void tearDown() {
		System.setOut(standardOut);
		System.setErr(standardErr);
	}

}
