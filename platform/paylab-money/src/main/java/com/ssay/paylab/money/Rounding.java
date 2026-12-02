package com.ssay.paylab.money;

/**
 * Explicit rounding policies for rate-based amounts (commission, fees). Allocation of a known total
 * never rounds: it uses the largest-remainder method so parts always sum to the total.
 */
public enum Rounding {
    /** Ties away from zero (0.5 kuruş → 1). The usual commercial rule. */
    HALF_UP,
    /** Ties to the even neighbour; unbiased over many operations. */
    HALF_EVEN,
    /** Towards zero; the party computing the amount never over-charges. */
    DOWN
}
