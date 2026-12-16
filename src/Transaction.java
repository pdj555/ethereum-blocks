import java.math.BigInteger;

public class Transaction implements Comparable<Transaction>{
	public static final String CONTRACT_CREATION_RECIPIENT = "contract_creation";

	private final int blockNumber;
	private final int index;
	private final BigInteger valueWei;
	private final boolean valueRounded;
	private final String fromAdr;
	private final String toAdr;
	private final boolean contractCreation;

	/**
	 * Constructs a Transaction.
	 * @param number The block the transaction is in
	 * @param index The transaction's position in its block
	 * @param valueWei The ETH the transaction moves from sender to recipient, in wei
	 * @param valueRounded Whether the export kept only a few significant digits of the value
	 * @param fromAdr The sender
	 * @param toAdr The recipient; blank for a contract creation
	 * @throws IllegalArgumentException if any parameter is invalid
	 */
	public Transaction(int number, int index, BigInteger valueWei, boolean valueRounded, String fromAdr, String toAdr) {
		if (number < 0) {
			throw new IllegalArgumentException("Block number cannot be negative");
		}
		if (index < 0) {
			throw new IllegalArgumentException("Transaction index cannot be negative");
		}
		if (valueWei == null || valueWei.signum() < 0) {
			throw new IllegalArgumentException("Value must be zero or more wei");
		}
		if (fromAdr == null || fromAdr.trim().isEmpty()) {
			throw new IllegalArgumentException("From address cannot be null or empty");
		}

		if (!EthereumAddressValidator.isValid(fromAdr)) {
			throw new IllegalArgumentException("Invalid from address format. Use 0x followed by 40 hex characters.");
		}
		boolean normalizedContractCreation = toAdr == null || toAdr.trim().isEmpty();
		if (!normalizedContractCreation && !EthereumAddressValidator.isValid(toAdr)) {
			throw new IllegalArgumentException("Invalid to address format. Use 0x followed by 40 hex characters.");
		}

		this.blockNumber = number;
		this.index = index;
		this.valueWei = valueWei;
		this.valueRounded = valueRounded;
		this.fromAdr = fromAdr;
		this.contractCreation = normalizedContractCreation;
		this.toAdr = normalizedContractCreation ? CONTRACT_CREATION_RECIPIENT : toAdr;
	}
	/**
	 * Returns the block's number
	 * @return The block number
	 */
	public int getBlockNumber() {
		return blockNumber;
	}


	/**
	 * Returns the index of the transaction
	 * @return Index of the transaction
	 */
	public int getIndex() {
		return index;
	}

	/** The ETH this transaction moves, in wei. Gas fees are not part of it. */
	public BigInteger getValueWei() {
		return valueWei;
	}

	public double valueEth() {
		return Wei.toEth(valueWei);
	}

	/** True when the export wrote the value in scientific notation, so it may be rounded. */
	public boolean isValueRounded() {
		return valueRounded;
	}

	/**
	 * Returns the original address of the transaction.
	 * @return The original address of the transaction.
	 */
	public String getFromAddress() {
		return fromAdr;
	}

	/**
	 * Returns the address where the transaction went.
	 * @return The address where the transaction went
	 */
	public String getToAddress() {
		return toAdr;
	}

	/**
	 * Returns whether the transaction creates a contract instead of sending to an existing address.
	 * @return true if this transaction creates a contract
	 */
	public boolean isContractCreation() {
		return contractCreation;
	}


	/**
	 * Prints the the transaction index for the associated block along with its block number.
	 */
	public String toString() {
		return "Transaction " + index + " for Block " + blockNumber;
	}

	/**
	 * Compares the indices of two transactions and returns the difference between them.
	 * @param t A transaction outside of the class
	 * @return The difference between the indices of two transactions
	 */
	public int compareTo(Transaction t) {
		if (this.getIndex() > t.getIndex()) {
			return 1;
		}
		else if (this.getIndex() == t.getIndex()) {
			return 0;
		}
		else {
			return -1;
		}
	}
}
