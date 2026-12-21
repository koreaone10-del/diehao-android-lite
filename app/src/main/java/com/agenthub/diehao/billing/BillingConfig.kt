package com.agenthub.diehao.billing

object BillingConfig {
    /** Maximum isolated accounts allowed on the free plan. */
    const val MAX_FREE_ACCOUNTS = 3

    /** Required payment amount in USDT (TRC20) — 6 decimals (3.00 USDT = 3_000_000). */
    const val REQUIRED_AMOUNT_USDT_MICRO = 3_000_000L
    const val REQUIRED_AMOUNT_DISPLAY = "3.00 USDT"

    /** Official Tether USDT TRC20 Smart Contract on Tron mainnet. */
    const val USDT_TRC20_CONTRACT = "TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t"

    /**
     * TODO: Replace with your real Tron TRC20 receiving wallet address (starts with 'T', 34 chars).
     * While this remains a placeholder, verification strictly refuses to unlock Pro.
     */
    const val PAYMENT_WALLET_ADDRESS = "YOUR_USDT_TRC20_WALLET_ADDRESS"

    /** Optional max age for a transaction to be accepted (30 days in ms). */
    const val MAX_TX_AGE_MS = 30L * 24L * 60L * 60L * 1000L

    /** Official TronGrid public REST API base URL. */
    const val TRONGRID_API_BASE = "https://api.trongrid.io"

    val isWalletConfigured: Boolean
        get() = PAYMENT_WALLET_ADDRESS != "YOUR_USDT_TRC20_WALLET_ADDRESS" &&
            PAYMENT_WALLET_ADDRESS.startsWith("T") &&
            PAYMENT_WALLET_ADDRESS.length == 34
}
