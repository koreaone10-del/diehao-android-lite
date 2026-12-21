package com.agenthub.diehao.billing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL

sealed class VerificationResult {
    data class Success(
        val txId: String,
        val amountUsdt: Double,
        val fromAddress: String,
        val toAddress: String,
        val blockTimestamp: Long
    ) : VerificationResult()

    data class Failure(val reason: String) : VerificationResult()
}

/**
 * Real on-chain USDT TRC20 transaction verifier using TronGrid's official REST API.
 * Checks:
 *  1) Wallet configuration sanity (refuses placeholder wallet).
 *  2) TXID 64-char hex format & local replay-protection ledger.
 *  3) On-chain execution status == SUCCESS and confirmed in a block.
 *  4) Contract strictly equals official Tether USDT TRC20 (TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t).
 *  5) Decoded transfer(address,uint256) calldata recipient matches configured wallet.
 *  6) Amount >= 3.00 USDT (3_000_000 micro-USDT).
 *  7) Transaction timestamp is within allowed freshness window.
 */
object Trc20PaymentVerifier {

    private val TXID_REGEX = Regex("^[0-9a-f]{64}$")
    // Function selector for TRC20 transfer(address,uint256)
    private const val TRANSFER_METHOD_SELECTOR = "a9059cbb"

    suspend fun verifyTransaction(
        rawTxId: String,
        expectedWallet: String = BillingConfig.PAYMENT_WALLET_ADDRESS,
        requiredMicroUsdt: Long = BillingConfig.REQUIRED_AMOUNT_USDT_MICRO,
        usedTxIds: Set<String>
    ): VerificationResult = withContext(Dispatchers.IO) {
        if (!BillingConfig.isWalletConfigured && expectedWallet == BillingConfig.PAYMENT_WALLET_ADDRESS) {
            return@withContext VerificationResult.Failure(
                "عنوان محفظة الاستلام غير مضبوط بعد. ضع عنوان USDT TRC20 داخل BillingConfig.kt أولاً."
            )
        }
        if (!TronBase58.isValidTronAddress(expectedWallet)) {
            return@withContext VerificationResult.Failure("عنوان محفظة الاستلام غير صالح على شبكة Tron.")
        }

        val txId = rawTxId.trim().lowercase().removePrefix("0x")
        if (!TXID_REGEX.matches(txId)) {
            return@withContext VerificationResult.Failure("صيغة TXID غير صالحة (يجب أن يكون 64 حرفاً بنظام Hex).")
        }
        if (usedTxIds.contains(txId)) {
            return@withContext VerificationResult.Failure("تم استخدام هذه المعاملة (TXID) مسبقاً ولا يمكن إعادة استخدامها.")
        }

        val expectedWalletHex = runCatching { TronBase58.base58CheckToHex(expectedWallet).lowercase() }
            .getOrElse {
                return@withContext VerificationResult.Failure("فشل التحقق من Checksum لعنوان المحفظة.")
            }
        val expectedContractHex = TronBase58.base58CheckToHex(BillingConfig.USDT_TRC20_CONTRACT).lowercase()

        // Step 1: Fetch raw transaction from TronGrid
        val txJsonStr = httpPostJson(
            url = "${BillingConfig.TRONGRID_API_BASE}/wallet/gettransactionbyid",
            body = JSONObject().put("value", txId).toString()
        ) ?: return@withContext VerificationResult.Failure("تعذّر الاتصال بشبكة TronGrid. تأكد من الإنترنت وأعد المحاولة.")

        val txJson = runCatching { JSONObject(txJsonStr) }.getOrElse {
            return@withContext VerificationResult.Failure("استجابة غير صالحة من شبكة TronGrid.")
        }
        if (!txJson.has("txID") || txJson.optString("txID").lowercase() != txId) {
            return@withContext VerificationResult.Failure("لم يتم العثور على هذه المعاملة على شبكة Tron الرئيسية.")
        }

        // Step 2: Check execution status == SUCCESS
        val retArray = txJson.optJSONArray("ret")
        val contractRet = retArray?.optJSONObject(0)?.optString("contractRet", "") ?: ""
        if (contractRet != "SUCCESS") {
            return@withContext VerificationResult.Failure("المعاملة غير ناجحة على الشبكة (الحالة: ${contractRet.ifBlank { "UNKNOWN" }}).")
        }

        // Step 3: Verify TRC20 TriggerSmartContract + USDT contract + decode transfer(to, amount)
        val rawData = txJson.optJSONObject("raw_data")
            ?: return@withContext VerificationResult.Failure("بيانات المعاملة ناقصة.")
        val contracts = rawData.optJSONArray("contract")
        val contractObj = contracts?.optJSONObject(0)
            ?: return@withContext VerificationResult.Failure("لا يوجد عقد ذكي في المعاملة.")

        if (contractObj.optString("type") != "TriggerSmartContract") {
            return@withContext VerificationResult.Failure("هذه ليست معاملة عقد ذكي TRC20 (USDT).")
        }

        val parameterValue = contractObj.optJSONObject("parameter")?.optJSONObject("value")
            ?: return@withContext VerificationResult.Failure("تعذّر قراءة معاملات العقد الذكي.")

        val contractAddrHex = parameterValue.optString("contract_address", "").lowercase()
        if (contractAddrHex != expectedContractHex) {
            return@withContext VerificationResult.Failure("العقد الذكي لا يطابق عقد Tether USDT TRC20 الرسمي.")
        }

        val ownerAddrHex = parameterValue.optString("owner_address", "").lowercase()
        val dataHex = parameterValue.optString("data", "").lowercase()

        val decoded = decodeTrc20Transfer(dataHex)
            ?: return@withContext VerificationResult.Failure("المعاملة لا تحتوي على دالة transfer(address,uint256) صالحة.")

        val (recipientHex41, amountBig) = decoded
        if (recipientHex41 != expectedWalletHex) {
            return@withContext VerificationResult.Failure("المستلم في المعاملة لا يطابق عنوان المحفظة المطلوب.")
        }
        if (amountBig < BigInteger.valueOf(requiredMicroUsdt)) {
            val actualUsdt = amountBig.toDouble() / 1_000_000.0
            return@withContext VerificationResult.Failure(
                "المبلغ المحوّل أقل من المطلوب (المستلم: ${"%.2f".format(actualUsdt)} USDT، المطلوب: ${BillingConfig.REQUIRED_AMOUNT_DISPLAY})."
            )
        }

        // Step 4: Verify block confirmation via gettransactioninfobyid
        val infoJsonStr = httpPostJson(
            url = "${BillingConfig.TRONGRID_API_BASE}/wallet/gettransactioninfobyid",
            body = JSONObject().put("value", txId).toString()
        ) ?: return@withContext VerificationResult.Failure("تعذّر التحقق من تأكيد البلوك. حاول بعد لحظات.")

        val infoJson = runCatching { JSONObject(infoJsonStr) }.getOrElse {
            return@withContext VerificationResult.Failure("استجابة غير صالحة عند التحقق من تأكيد البلوك.")
        }
        val blockNumber = infoJson.optLong("blockNumber", 0L)
        if (blockNumber <= 0L) {
            return@withContext VerificationResult.Failure("المعاملة لا تزال قيد الانتظار ولم تُؤكَّد في بلوك بعد.")
        }

        val blockTimestamp = infoJson.optLong("blockTimeStamp", rawData.optLong("timestamp", 0L))
        if (blockTimestamp > 0L) {
            val ageMs = System.currentTimeMillis() - blockTimestamp
            if (ageMs > BillingConfig.MAX_TX_AGE_MS) {
                return@withContext VerificationResult.Failure("تاريخ المعاملة قديم جداً (تجاوز 30 يوماً).")
            }
        }

        val receiptResult = infoJson.optJSONObject("receipt")?.optString("result", "") ?: ""
        if (receiptResult.isNotBlank() && receiptResult != "SUCCESS") {
            return@withContext VerificationResult.Failure("فشل تنفيذ التحويل في إيصال العقد: $receiptResult")
        }

        val fromBase58 = runCatching { TronBase58.hexToBase58Check(ownerAddrHex) }.getOrDefault(ownerAddrHex)
        val toBase58 = runCatching { TronBase58.hexToBase58Check(recipientHex41) }.getOrDefault(expectedWallet)

        VerificationResult.Success(
            txId = txId,
            amountUsdt = amountBig.toDouble() / 1_000_000.0,
            fromAddress = fromBase58,
            toAddress = toBase58,
            blockTimestamp = blockTimestamp
        )
    }

    /**
     * Decodes ABI-encoded TRC20 transfer(address,uint256):
     *   [0..7]   method selector: a9059cbb
     *   [8..71]  32-byte padded address (last 40 hex chars = 20-byte address)
     *   [72..135] 32-byte uint256 token amount (6 decimals for USDT)
     */
    private fun decodeTrc20Transfer(dataHex: String): Pair<String, BigInteger>? {
        if (dataHex.length < 136 || !dataHex.startsWith(TRANSFER_METHOD_SELECTOR)) return null
        return runCatching {
            val addr20Hex = dataHex.substring(32, 72)
            val addr41Hex = "41$addr20Hex"
            val amountHex = dataHex.substring(72, 136)
            val amount = BigInteger(amountHex, 16)
            addr41Hex to amount
        }.getOrNull()
    }

    private fun httpPostJson(url: String, body: String): String? {
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 12_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }
            conn.outputStream.use { os ->
                os.write(body.toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }
        }.getOrNull()
    }
}
