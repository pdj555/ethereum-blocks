/**
 * Ether amounts stay in wei, as bigint, so sums are exact; they become ETH numbers
 * only to be shown. The same rules as src/Wei.java.
 */

const NUMBER = /^(\d+)(?:\.(\d+))?(?:[eE]([+-]?\d+))?$/;
/** 2^256 has 78 digits; no Ethereum quantity is longer. */
const MAX_DIGITS = 78;

/**
 * An unsigned whole number of wei, written plainly or in scientific notation
 * ("5.77E+17", as spreadsheets save large numbers). Scientific notation keeps only
 * a few significant digits, so such a value is flagged as rounded. Null when the
 * text is not a whole number of wei.
 */
export function parseWei(text: string): { wei: bigint; rounded: boolean } | null {
  const value = text.trim();
  const match = value.length <= 2 * MAX_DIGITS ? NUMBER.exec(value) : null;
  if (!match) {
    return null;
  }
  const [, whole, fraction = "", exponentText] = match;
  const rounded = exponentText !== undefined;
  const digits = (whole + fraction).replace(/^0+/, "");
  const significant = digits.replace(/0+$/, "");
  if (!significant) {
    return { wei: BigInt(0), rounded };
  }
  const shift = Number(exponentText ?? "0") - fraction.length + (digits.length - significant.length);
  // A fraction of a wei, or more digits than any quantity has.
  if (shift < 0 || significant.length + shift > MAX_DIGITS) {
    return null;
  }
  return { wei: BigInt(significant + "0".repeat(shift)), rounded };
}

/** The nearest double to the exact decimal, as Java's BigDecimal.doubleValue() gives. */
export function weiToEth(wei: bigint): number {
  const negative = wei < BigInt(0);
  const digits = (negative ? -wei : wei).toString().padStart(19, "0");
  return Number(`${negative ? "-" : ""}${digits.slice(0, -18)}.${digits.slice(-18)}`);
}
