package com.webjected.agentmesh

import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.webjected.agentmesh.ui.components.ChatComposerDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ChatComposerDefaultsTest {

    @Test
    fun composerKeyboardOptions_useDefaultImeActionForNewlineInsteadOfSend() {
        val options = ChatComposerDefaults.inputKeyboardOptions
        assertEquals(ImeAction.Default, options.imeAction)
        assertNotEquals(ImeAction.Send, options.imeAction)
        assertEquals(KeyboardCapitalization.Sentences, options.capitalization)
    }
}
