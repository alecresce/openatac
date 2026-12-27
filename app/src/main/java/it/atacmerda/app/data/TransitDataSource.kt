package it.atacmerda.app.data

/** A complete real network + engine pair that the UI can render. */
class RealDataSource(
    val realNetwork: RealNetwork,
    val realEngine: RealTransitEngine,
    val info: SnapshotInfo,
) {
    val network: TransitNetwork get() = realNetwork
    val engine: TransitEngine get() = realEngine
}
