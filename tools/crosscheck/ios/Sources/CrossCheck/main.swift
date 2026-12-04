// SPDX-License-Identifier: AGPL-3.0-or-later
//
// iPhone <-> Android check, the iPhone half (the Android half is
// core/src/test/kotlin/.../CrossCheck.kt, with the same variants and sample content).
//
//   CrossCheck write DIR   saves the samples with the iPhone engine, with their dumps
//   CrossCheck verify DIR  reads files another engine saved and compares the dumps
//   CrossCheck merge ANDROID_DIR IPHONE_DIR OUT.json   merges the two engines' samples both ways
//
// The dump is the iPhone engine's own test dump (KDBXTests.dump).
import Foundation
import KeePassCore

// MARK: - Dump (as KDBXTests.dump)

func hex(_ data: Data) -> String { data.map { String(format: "%02x", $0) }.joined() }

func groupPath(_ g: KPGroup?) -> String {
    guard let g, g.parent != nil else { return "" }
    let parent = groupPath(g.parent)
    return parent.isEmpty ? g.name : parent + "/" + g.name
}

func dump(_ db: Database) -> [String: Any] {
    var entries: [[String: Any]] = []
    for e in db.allEntries {
        var custom: [String: String] = [:]
        for f in e.customFields where f.key != "otp" { custom[f.key] = f.value } // pykeepass hides otp
        var attachments: [[String]] = e.attachments.map { [$0.name, hex(Hash.sha256($0.data))] }
        attachments.sort { $0[0] == $1[0] ? $0[1] < $1[1] : $0[0] < $1[0] }
        entries.append([
            "uuid": e.uuid.uuidString,
            "title": e.title,
            "username": e.userName,
            "password": e.password,
            "url": e.url,
            "notes": e.notes.replacingOccurrences(of: "\r\n", with: "\n"),
            "tags": e.tags.sorted(),
            "custom": custom,
            "attachments": attachments,
            "history": e.history.count,
            "group": groupPath(e.parent),
        ])
    }
    entries.sort { ($0["uuid"] as! String) < ($1["uuid"] as! String) }
    var d: [String: Any] = [
        "name": db.meta.databaseName,
        "entries": entries,
        "groups": db.allGroups.map(groupPath).sorted(),
        "cipher": db.settings.cipher == .aes256 ? "aes256" : "chacha20",
        "version": [Int(db.settings.formatVersion >> 16), Int(db.settings.formatVersion & 0xFFFF)],
    ]
    switch db.settings.kdf {
    case .aes: d["kdf"] = "aeskdf"
    case .argon2(let p): d["kdf"] = p.variant == .id ? "argon2id" : "argon2"
    }
    return d
}

func canonical(_ obj: Any) throws -> String {
    let data = try JSONSerialization.data(withJSONObject: obj, options: [.sortedKeys, .prettyPrinted])
    return String(decoding: data, as: UTF8.self)
}

// MARK: - Samples (as CrossCheck.kt)

struct Variant {
    let name: String
    let cipher: Cipher
    let kdf: () -> KDFParameters
    let compression: Bool
    let password: String?
    let withKeyFile: Bool
}

/// Light Argon2 settings: the check is about the format, not the strength.
func argon2(_ variant: Argon2.Variant) -> KDFParameters {
    .argon2(.init(variant: variant, salt: SecureRandom.bytes(32), iterations: 2, memoryBytes: 1024 * 1024, parallelism: 2))
}

let variants = [
    Variant(name: "aes_argon2id", cipher: .aes256, kdf: { argon2(.id) }, compression: true, password: "correct horse", withKeyFile: false),
    Variant(name: "chacha20_argon2d_keyfile", cipher: .chacha20, kdf: { argon2(.d) }, compression: true, password: "correct horse", withKeyFile: true),
    Variant(name: "aes_aeskdf_uncompressed", cipher: .aes256, kdf: { .aes(rounds: 1000, seed: SecureRandom.bytes(32)) }, compression: false, password: "correct horse", withKeyFile: false),
    Variant(name: "chacha20_aeskdf_keyfile_only", cipher: .chacha20, kdf: { .aes(rounds: 1000, seed: SecureRandom.bytes(32)) }, compression: true, password: nil, withKeyFile: true),
    Variant(name: "aes_argon2d_empty_password", cipher: .aes256, kdf: { argon2(.d) }, compression: true, password: "", withKeyFile: true),
]

/// A database that uses every feature the dump compares, with awkward text everywhere.
func sample(name: String, settings: DatabaseSettings) -> Database {
    let db = Database.create(name: name, settings: settings)
    let internet = db.root.groups.first { $0.name == "Internet" }!

    let e = db.createEntry(in: internet)
    e.title = "Example <&> \"quoted\" 'single'"
    e.userName = "alice@example.com"
    e.password = "pä$$wörd 🔐 <xml>&"
    e.url = "https://example.com/login"
    e.notes = "line one\nline two\ttabbed\n\nÜnïcödé: 東京 – مرحبا – Ελληνικά"
    e.tags = ["work", "web", "ünïcode"]
    e.setValue("12345", for: "PIN", protected: true)
    e.setValue("plain value", for: "Plain")
    e.setValue("", for: "Empty field")
    e.setValue("otpauth://totp/Example:alice?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&issuer=Example", for: "otp", protected: true)
    e.attachments.append(Attachment(name: "hello.txt", data: Data("hello world".utf8)))
    e.attachments.append(Attachment(name: "copy of hello.txt", data: Data("hello world".utf8)))
    e.backupToHistory(maxItems: db.meta.historyMaxItems)
    e.password = "changed once"
    e.backupToHistory(maxItems: db.meta.historyMaxItems)
    e.password = "changed twice"

    let app = db.createEntry(in: internet)
    app.title = "Android app link"
    app.userName = "bob"
    app.password = "app secret"
    app.url = "androidapp://com.example.bank"
    app.setValue("https://bank.example.com", for: "KP2A_URL_1")
    app.setValue("com.example.bank", for: "AndroidApp")

    let sub = db.createGroup(named: "Sub group", in: internet)
    let deeper = db.createGroup(named: "Deeper <&>", in: sub)
    let binary = db.createEntry(in: deeper)
    binary.title = "Binary"
    // 64 KiB of fixed pseudo-random bytes: not compressible, crosses block boundaries.
    let bytes = (0..<(64 * 1024)).map { i -> UInt8 in
        let x = Int32(truncatingIfNeeded: i) &* 1_103_515_245 &+ 12345
        return UInt8(truncatingIfNeeded: UInt32(bitPattern: x) >> 8)
    }
    binary.attachments.append(Attachment(name: "random.bin", data: Data(bytes)))
    binary.attachments.append(Attachment(name: "empty.dat", data: Data()))

    let long = db.createEntry(in: sub)
    long.title = "Long password"
    let alphabet = Array("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789!@#$%^&*()")
    long.password = String((0..<500).map { alphabet[$0 % alphabet.count] })

    db.createEntry(in: db.root).title = "Only a title"
    let untitled = db.createEntry(in: db.root)
    untitled.title = ""
    untitled.userName = "no title"
    let trash = db.createEntry(in: db.root)
    trash.title = "To delete"
    db.delete(trash)
    return db
}

// MARK: - Write and verify

func write(_ dir: URL, engine: String) throws {
    try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    let keyFile = KeyFile.generate()
    try keyFile.write(to: dir.appendingPathComponent("keyfile.keyx"))
    var files: [[String: Any]] = []
    for v in variants {
        let db = sample(name: "Cross-check (\(engine))",
                        settings: DatabaseSettings(cipher: v.cipher, compression: v.compression, kdf: v.kdf()))
        let key = try CompositeKey(password: v.password, keyFileData: v.withKeyFile ? keyFile : nil)
        let data = try KDBX.save(db, key: key)
        try data.write(to: dir.appendingPathComponent(v.name + ".kdbx"))
        // The dump of the saved file, as the other engine will see it.
        let json = try JSONSerialization.data(withJSONObject: dump(try KDBX.open(data, key: key)), options: [.sortedKeys])
        try json.write(to: dir.appendingPathComponent(v.name + ".json"))
        files.append([
            "file": v.name,
            "password": v.password.map { $0 as Any } ?? NSNull(),
            "keyFile": v.withKeyFile ? "keyfile.keyx" : NSNull(),
        ])
        print("wrote \(engine)/\(v.name)")
    }
    let manifest = try JSONSerialization.data(withJSONObject: ["engine": engine, "files": files], options: [.sortedKeys])
    try manifest.write(to: dir.appendingPathComponent("manifest.json"))
}

func verify(_ dir: URL) throws -> [String] {
    let manifest = try JSONSerialization.jsonObject(with: Data(contentsOf: dir.appendingPathComponent("manifest.json"))) as! [String: Any]
    let engine = manifest["engine"] as? String ?? "?"
    let files = manifest["files"] as? [[String: Any]] ?? []
    var problems: [String] = files.isEmpty ? ["no files in \(dir.path)"] : []
    for item in files {
        let name = item["file"] as! String
        do {
            let keyFile = try (item["keyFile"] as? String).map { try Data(contentsOf: dir.appendingPathComponent($0)) }
            let key = try CompositeKey(password: item["password"] as? String, keyFileData: keyFile)
            let db = try KDBX.open(try Data(contentsOf: dir.appendingPathComponent(name + ".kdbx")), key: key)
            let mine = try canonical(dump(db))
            let theirs = try canonical(try JSONSerialization.jsonObject(with: Data(contentsOf: dir.appendingPathComponent(name + ".json"))))
            if mine == theirs {
                print("ok  \(engine)/\(name)")
            } else {
                problems.append("\(name): read differently\n--- written by \(engine)\n\(theirs)\n--- read by iPhone\n\(mine)")
            }
        } catch {
            problems.append("\(name): \(error)")
        }
    }
    return problems
}

// MARK: - Merge (as CrossCheck.writeMerges in Kotlin)

let mergeSample = "aes_argon2id"
let mergePassword = "correct horse"

/// Merges the Android and iPhone copies of the sample both ways and writes the results, which must
/// equal the Android engine's for the same inputs.
func writeMerges(android: URL, iphone: URL, out: URL) throws {
    func open(_ dir: URL) throws -> Database {
        try KDBX.open(try Data(contentsOf: dir.appendingPathComponent(mergeSample + ".kdbx")),
                      key: try CompositeKey(password: mergePassword, keyFileData: nil))
    }
    func result(_ local: Database, _ remote: Database) -> [String: Any] {
        let s = local.merge(from: remote)
        return [
            "dump": dump(local),
            "fingerprint": hex(local.contentFingerprint()),
            "summary": [s.entriesAdded, s.entriesUpdated, s.entriesMoved, s.entriesDeleted,
                        s.groupsAdded, s.groupsUpdated, s.groupsMoved, s.groupsDeleted],
        ]
    }
    let results: [String: Any] = [
        "androidMergesIphone": result(try open(android), try open(iphone)),
        "iphoneMergesAndroid": result(try open(iphone), try open(android)),
        "androidMergesItself": result(try open(android), try open(android)),
    ]
    let json = try JSONSerialization.data(withJSONObject: results, options: [.sortedKeys])
    try json.write(to: out)
}

let args = CommandLine.arguments
if args.count == 5, args[1] == "merge" {
    do {
        try writeMerges(android: URL(fileURLWithPath: args[2], isDirectory: true),
                        iphone: URL(fileURLWithPath: args[3], isDirectory: true),
                        out: URL(fileURLWithPath: args[4]))
        exit(0)
    } catch {
        FileHandle.standardError.write(Data("error: \(error)\n".utf8))
        exit(1)
    }
}
guard args.count == 3, ["write", "verify"].contains(args[1]) else {
    FileHandle.standardError.write(Data("usage: CrossCheck write|verify DIR, or CrossCheck merge ANDROID_DIR IPHONE_DIR OUT.json\n".utf8))
    exit(2)
}
let dir = URL(fileURLWithPath: args[2], isDirectory: true)
do {
    if args[1] == "write" {
        try write(dir, engine: "iphone")
    } else {
        let problems = try verify(dir)
        for p in problems { FileHandle.standardError.write(Data("FAIL \(p)\n".utf8)) }
        exit(problems.isEmpty ? 0 : 1)
    }
} catch {
    FileHandle.standardError.write(Data("error: \(error)\n".utf8))
    exit(1)
}
