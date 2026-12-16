import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.regex.Pattern;

/** Ether amounts are kept in wei, exactly, and turned into ETH only to be shown. */
final class Wei {
    private Wei() {}

    private static final Pattern NUMBER = Pattern.compile("[0-9]+(\\.[0-9]+)?([eE][+-]?[0-9]+)?");
    /** 2^256 has 78 digits; no Ethereum quantity is longer. */
    private static final int MAX_DIGITS = 78;

    /**
     * An unsigned whole number of wei, written plainly or in scientific notation
     * ("5.77E+17", as spreadsheets save large numbers). Null when the text is not one.
     */
    static BigInteger parse(String text) {
        if (text == null || text.length() > 2 * MAX_DIGITS || !NUMBER.matcher(text).matches()) {
            return null;
        }
        BigDecimal value;
        try {
            value = new BigDecimal(text).stripTrailingZeros();
        } catch (NumberFormatException exponentTooLarge) {
            return null;
        }
        if (value.signum() == 0) {
            return BigInteger.ZERO;
        }
        // A fraction of a wei, or more digits than any quantity has.
        if (value.scale() > 0 || value.precision() - value.scale() > MAX_DIGITS) {
            return null;
        }
        return value.toBigInteger();
    }

    /** Scientific notation means the export kept only a few significant digits. */
    static boolean isRounded(String text) {
        return text.indexOf('e') >= 0 || text.indexOf('E') >= 0;
    }

    static double toEth(BigInteger wei) {
        return new BigDecimal(wei).movePointLeft(18).doubleValue();
    }

    static double toGwei(long wei) {
        return wei / 1e9;
    }
}
