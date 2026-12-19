import Foundation
import GoogleCast
import ComposeApp

/// Google Cast for the iOS player (IosCast.kt / AvPlayerAdapter's remote mode). Uses the Default Media
/// Receiver, as Android's CastOptionsProvider does, and hands it the same googlevideo stream URLs.
final class GoogleCastBridge: NSObject, CastBridge, GCKDiscoveryManagerListener, GCKSessionManagerListener,
    GCKRemoteMediaClientListener {
    static let shared = GoogleCastBridge()

    static func install() {
        IosAppHooksKt.iosSetCastBridge(bridge: shared)
    }

    private var isReady = false

    /// GoogleCast contacts Google as soon as it is set up, so that waits until the user looks for devices.
    private func setUpOnce() {
        guard !isReady else { return }
        isReady = true
        let criteria = GCKDiscoveryCriteria(applicationID: kGCKDefaultMediaReceiverApplicationID)
        let options = GCKCastOptions(discoveryCriteria: criteria)
        options.physicalVolumeButtonsWillControlDeviceVolume = true
        options.disableAnalyticsLogging = true
        options.disableDiscoveryAutostart = true
        GCKCastContext.setSharedInstanceWith(options)
        context.discoveryManager.add(self)
        context.sessionManager.add(self)
    }

    private var context: GCKCastContext { GCKCastContext.sharedInstance() }
    private var client: GCKRemoteMediaClient? {
        isReady ? context.sessionManager.currentCastSession?.remoteMediaClient : nil
    }

    // MARK: CastBridge

    func startDiscovery() {
        setUpOnce()
        context.discoveryManager.startDiscovery()
        publishDevices()
    }

    func stopDiscovery() {
        guard isReady else { return }
        context.discoveryManager.stopDiscovery()
    }

    func connect(id: String) {
        guard isReady, let device = context.discoveryManager.device(withUniqueID: id) else { return }
        context.sessionManager.startSession(with: device)
    }

    func disconnect() {
        guard isReady else { return }
        context.sessionManager.endSessionAndStopCasting(true)
    }

    func load(url: String, contentType: String, title: String, artist: String, artworkUrl: String?,
              positionMs: Int64, autoplay: Bool) {
        guard let client, let mediaUrl = URL(string: url) else { return }
        let metadata = GCKMediaMetadata(metadataType: .musicTrack)
        metadata.setString(title, forKey: kGCKMetadataKeyTitle)
        metadata.setString(artist, forKey: kGCKMetadataKeyArtist)
        if let artworkUrl, let image = URL(string: artworkUrl) {
            metadata.addImage(GCKImage(url: image, width: 544, height: 544))
        }
        let builder = GCKMediaInformationBuilder(contentURL: mediaUrl)
        builder.contentType = contentType
        builder.streamType = .buffered
        builder.metadata = metadata
        let options = GCKMediaLoadOptions()
        options.playPosition = TimeInterval(positionMs) / 1000
        options.autoplay = autoplay
        client.loadMedia(builder.build(), with: options)
    }

    func play() { client?.play() }

    func pause() { client?.pause() }

    func seek(positionMs: Int64) {
        let options = GCKMediaSeekOptions()
        options.interval = TimeInterval(positionMs) / 1000
        client?.seek(with: options)
    }

    // MARK: Reporting back to Kotlin

    private func publishDevices() {
        let manager = context.discoveryManager
        let connectedId = context.sessionManager.currentCastSession?.device.uniqueID
        var ids: [String] = []
        var names: [String] = []
        for index in 0..<manager.deviceCount {
            let device = manager.device(at: index)
            ids.append(device.uniqueID)
            names.append(device.friendlyName ?? device.modelName ?? "Cast device")
        }
        CastEvents.shared.devicesChanged(ids: ids, names: names, connectedId: connectedId)
    }

    func didUpdateDeviceList() { publishDevices() }

    func sessionManager(_ sessionManager: GCKSessionManager, didStart session: GCKCastSession) {
        session.remoteMediaClient?.add(self)
        CastEvents.shared.sessionChanged(deviceName: session.device.friendlyName ?? "Cast device")
        publishDevices()
    }

    func sessionManager(_ sessionManager: GCKSessionManager, didResumeCastSession session: GCKCastSession) {
        session.remoteMediaClient?.add(self)
        CastEvents.shared.sessionChanged(deviceName: session.device.friendlyName ?? "Cast device")
        publishDevices()
    }

    func sessionManager(_ sessionManager: GCKSessionManager, didEnd session: GCKCastSession, withError error: Error?) {
        session.remoteMediaClient?.remove(self)
        CastEvents.shared.sessionChanged(deviceName: nil)
        publishDevices()
    }

    func remoteMediaClient(_ client: GCKRemoteMediaClient, didUpdate mediaStatus: GCKMediaStatus?) {
        guard let status = mediaStatus else { return }
        let finished = status.playerState == .idle && status.idleReason == .finished
        let buffering = status.playerState == .buffering || status.playerState == .loading
        let duration = status.mediaInformation?.streamDuration ?? 0
        CastEvents.shared.statusChanged(
            playing: status.playerState == .playing,
            buffering: buffering,
            positionMs: Int64(client.approximateStreamPosition() * 1000),
            durationMs: duration.isFinite ? Int64(duration * 1000) : 0,
            finished: finished
        )
    }
}
