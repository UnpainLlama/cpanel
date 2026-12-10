package com.unpainllama.cpanel.contract

/**
 * Android broadcast names and component targets shared by CPANEL and
 * participating apps. These identifiers do not add protocol message types.
 */
object PanelProtocolContract {
    const val CONTROL_PERMISSION = "com.unpainllama.cpanel.permission.CONTROL"

    const val ACTION_TURN_OFF = "com.unpainllama.cpanel.action.TURN_OFF"
    const val ACTION_REPORT_STATE = "com.unpainllama.cpanel.action.REPORT_STATE"
    const val ACTION_PROTOCOL_RESPONSE = "com.unpainllama.cpanel.action.PROTOCOL_RESPONSE"

    const val PROTOCOL_VERSION = 1

    const val EXTRA_PROTOCOL_VERSION = "protocol_version"
    const val EXTRA_COMMAND_ID = "command_id"
    const val EXTRA_QUERY_ID = "query_id"
    const val EXTRA_PANEL_INSTANCE_ID = "panel_instance_id"
    const val EXTRA_RECOVERY_RECEIPT_ID = "recovery_receipt_id"
    const val EXTRA_PROTOCOL_RESPONSE_JSON = "protocol_response_json"

    const val PANEL_PACKAGE = "com.unpainllama.cpanel.app"
    const val PANEL_RESPONSE_COMPONENT =
        "com.unpainllama.cpanel.app.protocol.PanelProtocolResponseReceiver"
    const val COMMAND_RECEIVER_COMPONENT =
        "com.unpainllama.cpanel.shared.CpanelCommandReceiver"
}
