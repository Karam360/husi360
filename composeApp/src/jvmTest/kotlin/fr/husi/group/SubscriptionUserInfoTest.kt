package fr.husi.group

import fr.husi.database.ProxyGroup
import fr.husi.database.SagerDatabase
import fr.husi.database.SubscriptionBean
import fr.husi.fmt.FmtTestConstant
import fr.husi.ktx.applyDefaultValues
import fr.husi.test.HusiHttpKoinTest
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class SubscriptionUserInfoTest : HusiHttpKoinTest() {

    private suspend fun update(userInfo: String): SubscriptionBean {
        fakeHttp.nextResponseContent = FmtTestConstant.VLESS_GRPC_URL.encodeToByteArray()
        fakeHttp.nextResponseHeaders["Subscription-Userinfo"] = userInfo
        val subscription = SubscriptionBean().apply { link = "https://example.invalid/sub" }
        val group = ProxyGroup(name = "group", subscription = subscription).applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        RawUpdater.doUpdate(group, subscription, byUser = false, warnings = mutableListOf())

        return subscription
    }

    @Test
    fun `limited plan keeps what is left`() = runBlocking {
        val subscription = update("upload=1; download=2; total=10; expire=99")

        assertEquals(3L, subscription.bytesUsed)
        assertEquals(7L, subscription.bytesRemaining)
        assertEquals(99L, subscription.expiryDate)
    }

    @Test
    fun `used up plan has nothing left`() = runBlocking {
        assertEquals(0L, update("upload=1; download=12; total=10").bytesRemaining)
    }

    @Test
    fun `total of zero means no limit`() = runBlocking {
        assertEquals(-1L, update("upload=1; download=2; total=0").bytesRemaining)
    }
}
