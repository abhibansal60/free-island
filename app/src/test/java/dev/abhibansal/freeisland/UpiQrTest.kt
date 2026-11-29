package dev.abhibansal.freeisland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpiQrTest {
    @Test fun `a reusable UPI code retains the original encoded details`() {
        val payload = "upi://pay?pa=receiver%40example&pn=Asha%20Rao&cu=INR&mc=0000&sign=abc%2B123"
        val qr = checkNotNull(UpiQr.parse(payload))
        assertEquals(payload, qr.payload)
        assertEquals("receiver@example", qr.payee)
        assertEquals("Asha Rao", qr.name)
    }

    @Test fun `unsupported and ambiguous payment codes are rejected`() {
        val valid = "upi://pay?pa=receiver@example"
        for (payload in listOf(
            "${valid}&am=310", "${valid}&tr=ref", "${valid}&cu=USD",
            "${valid}&pa=other@example", "${valid}&p%61=other@example", "${valid}&pn=%E2%80%AE",
            "upi://pay?pn=Asha", "upi://pay?pa=missing-handle", "upi://mandate?pa=receiver@example",
            "upi://pay/path?pa=receiver@example", "upi://pay?pa=receiver@example#fragment", "upi://pay?pa=%zz",
            "https://example.com", "000201", "${valid}&sign=${"a".repeat(1024)}",
        )) {
            assertNull(payload, UpiQr.parse(payload))
        }
    }
}
