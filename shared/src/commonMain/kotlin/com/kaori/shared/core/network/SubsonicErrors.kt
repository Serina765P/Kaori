package com.kaori.shared.core.network

object SubsonicErrorCodes {
    const val GENERIC = 0
    const val MISSING_PARAMETER = 10
    const val INCOMPATIBLE_CLIENT = 20
    const val INCOMPATIBLE_SERVER = 30
    const val WRONG_CREDENTIALS = 40
    const val TOKEN_AUTH_UNSUPPORTED = 41
    const val AUTH_MECHANISM_UNSUPPORTED = 42
    const val CONFLICTING_AUTH = 43
    const val INVALID_API_KEY = 44
    const val NOT_AUTHORIZED = 50
    const val TRIAL_EXPIRED = 60
    const val NOT_FOUND = 70
}

object SubsonicErrorMessages {
    fun friendly(code: Int, serverMessage: String? = null): String = when (code) {
        SubsonicErrorCodes.WRONG_CREDENTIALS -> "用户名或密码错误（40）"
        SubsonicErrorCodes.TOKEN_AUTH_UNSUPPORTED -> "此账号不支持密码登录，请改用 API Key（41）"
        SubsonicErrorCodes.AUTH_MECHANISM_UNSUPPORTED -> "服务器不支持当前登录方式（42）"
        SubsonicErrorCodes.CONFLICTING_AUTH -> "登录参数冲突（43）"
        SubsonicErrorCodes.INVALID_API_KEY -> "API Key 无效或已过期（44）"
        SubsonicErrorCodes.MISSING_PARAMETER -> "请求参数缺失（10）"
        SubsonicErrorCodes.INCOMPATIBLE_CLIENT -> "客户端版本过旧（20）"
        SubsonicErrorCodes.INCOMPATIBLE_SERVER -> "服务器版本过旧（30）"
        SubsonicErrorCodes.NOT_AUTHORIZED -> "没有访问权限（50）"
        SubsonicErrorCodes.TRIAL_EXPIRED -> "服务器授权已到期（60）"
        SubsonicErrorCodes.NOT_FOUND -> "未找到内容（70）"
        else -> "请求失败（$code）"
    }
}

sealed class SubsonicException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    open val apiCode: Int? = null
    open val isCredentialError: Boolean = false
    open val isAutoRetryAllowed: Boolean = true
}

class SubsonicApiException(
    val code: Int,
    val serverMessage: String? = null,
    val helpUrl: String? = null,
) : SubsonicException(SubsonicErrorMessages.friendly(code, serverMessage)) {
    override val apiCode: Int get() = code
    override val isCredentialError: Boolean
        get() = code == SubsonicErrorCodes.WRONG_CREDENTIALS || code == SubsonicErrorCodes.INVALID_API_KEY
    override val isAutoRetryAllowed: Boolean get() = !isCredentialError
}

class SubsonicNetworkException(
    message: String = "无法连接服务器",
    cause: Throwable? = null,
) : SubsonicException(message, cause)

class SubsonicHttpException(
    val statusCode: Int,
    message: String = "服务器错误（HTTP $statusCode）",
) : SubsonicException(message)

class SubsonicProtocolException(
    message: String = "无法解析服务器响应",
    cause: Throwable? = null,
) : SubsonicException(message, cause)
