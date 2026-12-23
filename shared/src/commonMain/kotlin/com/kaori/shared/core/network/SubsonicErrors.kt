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
        SubsonicErrorCodes.WRONG_CREDENTIALS ->
            "用户名或密码错误（错误码 40）。请检查服务器账号信息；为避免触发 Navidrome 限流，不会自动重试。"
        SubsonicErrorCodes.TOKEN_AUTH_UNSUPPORTED ->
            "当前账号不支持 Token 认证（错误码 41），请改用 API Key。"
        SubsonicErrorCodes.AUTH_MECHANISM_UNSUPPORTED ->
            "服务器不支持当前认证方式（错误码 42），请检查认证模式或改用 API Key。"
        SubsonicErrorCodes.CONFLICTING_AUTH ->
            "认证参数冲突（错误码 43），请仅保留一种认证方式。"
        SubsonicErrorCodes.INVALID_API_KEY ->
            "API Key 无效或已被吊销（错误码 44）。请在 Navidrome 中重新生成；不会自动重试。"
        SubsonicErrorCodes.MISSING_PARAMETER ->
            "请求缺少必要参数（错误码 10）。"
        SubsonicErrorCodes.INCOMPATIBLE_CLIENT ->
            "客户端协议版本不兼容（错误码 20），请升级应用。"
        SubsonicErrorCodes.INCOMPATIBLE_SERVER ->
            "服务器协议版本不兼容（错误码 30），请升级 Navidrome。"
        SubsonicErrorCodes.NOT_AUTHORIZED ->
            "当前账号无权执行该操作（错误码 50）。"
        SubsonicErrorCodes.TRIAL_EXPIRED ->
            "服务器试用期已结束（错误码 60）。"
        SubsonicErrorCodes.NOT_FOUND ->
            "服务器未找到请求的内容（错误码 70）。"
        else -> serverMessage?.takeIf { it.isNotBlank() }
            ?: "服务器返回错误（错误码 $code）。"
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
    message: String = "无法连接服务器，请检查服务器地址与网络连接。",
    cause: Throwable? = null,
) : SubsonicException(message, cause)

class SubsonicHttpException(
    val statusCode: Int,
    message: String = "服务器响应异常（HTTP $statusCode）。",
) : SubsonicException(message)

class SubsonicProtocolException(
    message: String = "无法解析服务器响应。",
    cause: Throwable? = null,
) : SubsonicException(message, cause)
