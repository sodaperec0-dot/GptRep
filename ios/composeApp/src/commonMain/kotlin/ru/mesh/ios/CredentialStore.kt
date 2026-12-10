package ru.mesh.ios

/** Swift implements the secure store with Security.framework. */
interface CredentialStore {
    fun read(): String?
    fun write(token: String): Boolean
    fun clear(): Boolean
    fun readAppearance(): String?
    fun writeAppearance(value: String)
}
