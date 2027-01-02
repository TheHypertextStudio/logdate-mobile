import SwiftUI

#if canImport(FirebaseCore)
import FirebaseCore
#endif

/// Where versions that reported crashes to Firebase kept an account identifier.
private let crashReportingUserIdKey = "logdate.crashReportingUserId"

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate

    init() {
        UserDefaults.standard.removeObject(forKey: crashReportingUserIdKey)
        configureFirebase()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }

    private func configureFirebase() {
        #if canImport(FirebaseCore)
        // FirebaseApp.configure() reads GoogleService-Info.plist from the bundle and raises
        // an uncaught NSException if the plist is absent. The plist is gitignored — drop the
        // iOS Firebase project's plist into iosApp/iosApp/ before shipping a build that needs
        // Firebase Analytics. Skip configuration entirely when the plist is missing so dev builds
        // (and CI without secrets) launch normally.
        guard Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil else {
            return
        }
        if FirebaseApp.app() == nil {
            FirebaseApp.configure()
        }
        #endif
    }
}
