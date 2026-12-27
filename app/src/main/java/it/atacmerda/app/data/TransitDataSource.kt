package it.atacmerda.app.data

/** A complete network + engine pair that the UI can render. */
interface TransitDataSource {
    val network: TransitNetwork
    val engine: TransitEngine
    val isReal: Boolean
}

class DemoDataSource(
    override val network: TransitNetwork = DemoNetwork,
    override val engine: TransitEngine = DemoTransitEngine(DemoNetwork),
) : TransitDataSource {
    override val isReal: Boolean = false
}

class RealDataSource(
    val realNetwork: RealNetwork,
    val realEngine: RealTransitEngine,
    val info: SnapshotInfo,
) : TransitDataSource {
    override val network: TransitNetwork get() = realNetwork
    override val engine: TransitEngine get() = realEngine
    override val isReal: Boolean = true
}
