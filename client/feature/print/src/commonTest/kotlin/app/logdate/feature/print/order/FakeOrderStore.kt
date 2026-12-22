package app.logdate.feature.print.order

class FakeOrderStore(
    var saved: String? = null,
) : PretendOrderStore {
    override suspend fun read(): String? = saved

    override suspend fun write(orders: String) {
        saved = orders
    }
}
