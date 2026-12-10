import Foundation
import Security
import ComposeApp

final class KeychainStore: NSObject, CredentialStore {
    private let service = "ru.mesh.expressive.ios.remesh"
    private let account = "credential"
    private var query: [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: service,
         kSecAttrAccount as String: account,
         kSecAttrSynchronizable as String: false]
    }
    func read() -> String? {
        var request = query
        request[kSecReturnData as String] = true
        request[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: CFTypeRef?
        guard SecItemCopyMatching(request as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }
    func write(token: String) -> Bool {
        let data = Data(token.utf8)
        let attrs = [kSecValueData as String: data] as CFDictionary
        let status = SecItemUpdate(query as CFDictionary, attrs)
        if status == errSecSuccess { return true }
        guard status == errSecItemNotFound else { return false }
        var item = query
        item[kSecValueData as String] = data
        item[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        return SecItemAdd(item as CFDictionary, nil) == errSecSuccess
    }
    func readAppearance() -> String? { UserDefaults.standard.string(forKey: "auroraAppearance") }
    func writeAppearance(value: String) { UserDefaults.standard.set(value, forKey: "auroraAppearance") }
    func clear() -> Bool {
        let status = SecItemDelete(query as CFDictionary)
        return status == errSecSuccess || status == errSecItemNotFound
    }
}
