// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
// Invoked by build.py. The signing secret only crosses pipes between local processes.
import Foundation
import Security

func fail(_ code: OSStatus) -> Never {
    FileHandle.standardError.write(Data("Keychain OSStatus \(code)\n".utf8))
    exit(1)
}

guard CommandLine.arguments.count == 2, isatty(STDOUT_FILENO) == 0 else { exit(2) }
var item: [String: Any] = [
    kSecClass as String: kSecClassGenericPassword,
    kSecAttrService as String: "local.linkguard.app.signing",
    kSecAttrAccount as String: "linkguard"
]
switch CommandLine.arguments[1] {
case "add":
    guard isatty(STDIN_FILENO) == 0 else { exit(2) }
    let bytes = FileHandle.standardInput.readDataToEndOfFile()
    guard bytes.count >= 32 && bytes.count < 128 else { exit(2) }
    item[kSecAttrLabel as String] = "跳转管家 · Android 签名"
    item[kSecValueData as String] = bytes
    let status = SecItemAdd(item as CFDictionary, nil)
    guard status == errSecSuccess else { fail(status) }
case "read":
    item[kSecReturnData as String] = true
    item[kSecMatchLimit as String] = kSecMatchLimitOne
    var result: CFTypeRef?
    let status = SecItemCopyMatching(item as CFDictionary, &result)
    if status == errSecItemNotFound { exit(3) }
    guard status == errSecSuccess, let bytes = result as? Data else { fail(status) }
    FileHandle.standardOutput.write(bytes)
default:
    exit(2)
}
