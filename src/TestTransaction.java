import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.io.PrintStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TestTransaction {

	private final PrintStream standardOut = System.out;
	private final ByteArrayOutputStream outputStreamCaptor = new ByteArrayOutputStream();

	// Valid 42-char Ethereum addresses for testing
	private static final String TEST_FROM = "0x89abcdef0123456789abcdef0123456789abcdef";
	private static final String TEST_TO   = "0x1234567890abcdef1234567890abcdef12345678";

	@BeforeEach
	public void setUp() {
		System.setOut(new PrintStream(outputStreamCaptor));
	}

	private static final BigInteger ONE_AND_A_HALF_ETH = new BigInteger("1500000000000000000");

	@Test
	void testValueIsTheEthMovedNotTheGas() {
		Transaction t = new Transaction(1, 0, ONE_AND_A_HALF_ETH, false, TEST_FROM, TEST_TO);
		assertEquals(ONE_AND_A_HALF_ETH, t.getValueWei());
		assertEquals(1.5, t.valueEth());
		assertFalse(t.isValueRounded());
	}

	@Test
	void testWeiParsesPlainAndScientificNotation() {
		assertEquals(new BigInteger("577000000000000000"), Wei.parse("5.77E+17"));
		assertEquals(new BigInteger("26500000000000000000"), Wei.parse("2.65e19"));
		assertEquals(new BigInteger("115792089237316195423570985008687907853269984665640564039457584007913129639935"),
			Wei.parse("115792089237316195423570985008687907853269984665640564039457584007913129639935"));
		assertEquals(BigInteger.ZERO, Wei.parse("0"));
		assertEquals(BigInteger.ZERO, Wei.parse("0.0E+5"));
		assertTrue(Wei.isRounded("5.77E+17"));
		assertFalse(Wei.isRounded("577000000000000000"));
	}

	@Test
	void testWeiRejectsWhatIsNotAWholeNumberOfWei() {
		assertNull(Wei.parse("-1"));
		assertNull(Wei.parse("0.5"));
		assertNull(Wei.parse("1.5E-1"));
		assertNull(Wei.parse("1E-999999999"));
		assertNull(Wei.parse("1E+999999999"));
		assertNull(Wei.parse("1E+99999999999999"));
		assertNull(Wei.parse("1" + "0".repeat(78)));
		assertNull(Wei.parse("NaN"));
		assertNull(Wei.parse("0x10"));
		assertNull(Wei.parse(""));
	}

	@Test
	void testToString() {
		int number = 1234567;
		int index = 0;
		Transaction t = new Transaction(number, index, BigInteger.TEN, false, TEST_FROM, TEST_TO);
		System.out.println(t);
		assertTrue(outputStreamCaptor.toString().contains("Transaction 0 for Block 1234567"));
	}

	@AfterEach
	public void tearDown() {
		System.setOut(standardOut);
	}

	@Test
	void testConstructorAndGetters() {
		int number = 1234567;
		int index = 0;
		Transaction t = new Transaction(number, index, BigInteger.TEN, true, TEST_FROM, TEST_TO);
		assertEquals(number, t.getBlockNumber());
		assertEquals(index, t.getIndex());
		assertEquals(BigInteger.TEN, t.getValueWei());
		assertTrue(t.isValueRounded());
		assertEquals(TEST_FROM, t.getFromAddress());
		assertEquals(TEST_TO, t.getToAddress());
		assertFalse(t.isContractCreation());
	}

	@Test
	void testInvalidAddressThrows() {
		String nonHexAddress = "0x" + "z".repeat(40);
		assertThrows(IllegalArgumentException.class, () ->
			new Transaction(1, 0, BigInteger.TEN, false, "0x", "0x"));
		assertThrows(IllegalArgumentException.class, () ->
			new Transaction(1, 0, BigInteger.TEN, false, "bad", TEST_TO));
		assertThrows(IllegalArgumentException.class, () ->
			new Transaction(1, 0, BigInteger.TEN, false, TEST_FROM, "bad"));
		assertThrows(IllegalArgumentException.class, () ->
			new Transaction(1, 0, BigInteger.TEN, false, nonHexAddress, TEST_TO));
		assertThrows(IllegalArgumentException.class, () ->
			new Transaction(1, 0, BigInteger.TEN, false, TEST_FROM, nonHexAddress));
	}

	@Test
	void testContractCreationTransactionAllowsBlankRecipient() {
		Transaction t = new Transaction(1, 0, BigInteger.TEN, false, TEST_FROM, "");
		assertTrue(t.isContractCreation());
		assertEquals(Transaction.CONTRACT_CREATION_RECIPIENT, t.getToAddress());
	}

	@Test
	void testNegativeValuesThrow() {
		assertThrows(IllegalArgumentException.class, () ->
			new Transaction(-1, 0, BigInteger.TEN, false, TEST_FROM, TEST_TO));
		assertThrows(IllegalArgumentException.class, () ->
			new Transaction(1, -1, BigInteger.TEN, false, TEST_FROM, TEST_TO));
		assertThrows(IllegalArgumentException.class, () ->
			new Transaction(1, 0, BigInteger.valueOf(-1), false, TEST_FROM, TEST_TO));
		assertThrows(IllegalArgumentException.class, () ->
			new Transaction(1, 0, null, false, TEST_FROM, TEST_TO));
	}

	@Test
	void testCompareTo() {
		Transaction a = new Transaction(1, 5, BigInteger.TEN, false, TEST_FROM, TEST_TO);
		Transaction b = new Transaction(1, 10, BigInteger.TEN, false, TEST_FROM, TEST_TO);
		assertTrue(a.compareTo(b) < 0);
		assertTrue(b.compareTo(a) > 0);
		assertEquals(0, a.compareTo(a));
	}
}
