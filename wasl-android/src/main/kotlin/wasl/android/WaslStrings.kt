package wasl.android

import androidx.annotation.StringRes

public object WaslStrings {
    @StringRes
    public fun failure(code: String): Int = when (code) {
        "account_signed_out" -> R.string.wasl_failure_account_signed_out
        "account_no_credit" -> R.string.wasl_failure_account_no_credit
        "account_limit" -> R.string.wasl_failure_account_limit
        "provider_down" -> R.string.wasl_failure_provider_down
        "provider_unreachable" -> R.string.wasl_failure_provider_unreachable
        "model_unavailable" -> R.string.wasl_failure_model_unavailable
        "answer_interrupted" -> R.string.wasl_failure_answer_interrupted
        "guard_stopped" -> R.string.wasl_failure_guard_stopped
        "site_not_connected" -> R.string.wasl_failure_site_not_connected
        "conversation_too_long" -> R.string.wasl_failure_conversation_too_long
        "stream_gap" -> R.string.wasl_failure_stream_gap
        "engine_timeout" -> R.string.wasl_failure_engine_timeout
        "renderer_gone" -> R.string.wasl_failure_renderer_gone
        "webview_outdated" -> R.string.wasl_failure_webview_outdated
        "sign_in_cancelled" -> R.string.wasl_failure_sign_in_cancelled
        "sign_in_lost" -> R.string.wasl_failure_sign_in_lost
        "sign_in_failed" -> R.string.wasl_failure_sign_in_failed
        "browser_missing" -> R.string.wasl_failure_browser_missing
        "sheet_not_partial" -> R.string.wasl_failure_sheet_not_partial
        "site_not_linked" -> R.string.wasl_failure_site_not_linked
        "channel_lost" -> R.string.wasl_failure_channel_lost
        "page_failed" -> R.string.wasl_failure_page_failed
        "tab_closed" -> R.string.wasl_failure_tab_closed
        "engine_restarted" -> R.string.wasl_failure_engine_restarted
        "page_silent" -> R.string.wasl_failure_page_silent
        else -> R.string.wasl_failure_other
    }
}
