package com.deepugupta.wispr

import android.app.Activity
import android.os.Bundle
import android.widget.EditText

/** A plain text box for testing the keyboard. Debug builds only. */
class TypeActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(EditText(this).apply { hint = "type here"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE; gravity = android.view.Gravity.TOP; setPadding(40, 200, 40, 0); requestFocus() })
    }
}
