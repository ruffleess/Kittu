package io.github.ruffleess.kittu.data

import kotlinx.serialization.Serializable

@Serializable
data class Account(
    val cookie: String,
    val visitorData: String? = null,
    val dataSyncId: String? = null,
    val name: String? = null,
    val email: String? = null,
    val handle: String? = null,
    val avatar: String? = null,
)

@Serializable
data class AccountState(val account: Account? = null)

object AccountStore : JsonStore<AccountState>("account.json", AccountState.serializer(), AccountState(), noBackup = true) {
    val account: Account? get() = state.value.account
    val signedIn: Boolean get() = account?.cookie?.contains("SAPISID") == true

    fun signIn(account: Account) = set(AccountState(account))

    fun signOut() = set(AccountState())

    fun updateCookie(cookie: String) = update { current -> current.copy(account = current.account?.copy(cookie = cookie)) }
}
