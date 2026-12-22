package app.logdate.feature.print.order

import app.logdate.client.datastore.KeyValueStorage

/** Keeps test orders in the app's own storage. [PretendOrderCodec] bounds how much that can be. */
class StoredPretendOrders(
    private val storage: KeyValueStorage,
) : PretendOrderStore {
    override suspend fun read(): String? = storage.getString(KEY)

    override suspend fun write(orders: String) = storage.putString(KEY, orders)

    private companion object {
        const val KEY = "print.pretendOrders"
    }
}
