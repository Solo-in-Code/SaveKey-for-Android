// swift-tools-version:5.9
// SPDX-License-Identifier: AGPL-3.0-or-later
//
// iPhone <-> Android check, the iPhone half: the iPhone app's KeePassCore engine writes and
// reads the test databases. SAVEKEY_IOS_REPO points to a checkout of SaveKey-for-Iphone
// (default: ios-app next to this repository's root, as in .github/workflows/crosscheck.yml).
import Foundation
import PackageDescription

let iosRepo = ProcessInfo.processInfo.environment["SAVEKEY_IOS_REPO"] ?? "../../../ios-app"

let package = Package(
    name: "CrossCheck",
    platforms: [.macOS(.v13)],
    dependencies: [.package(path: iosRepo + "/Packages/KeePassCore")],
    targets: [
        .executableTarget(
            name: "CrossCheck",
            dependencies: [.product(name: "KeePassCore", package: "KeePassCore")],
            path: "Sources/CrossCheck"
        ),
    ]
)
