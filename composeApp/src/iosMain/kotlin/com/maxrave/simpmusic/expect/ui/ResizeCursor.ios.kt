package com.maxrave.simpmusic.expect.ui

import androidx.compose.ui.input.pointer.PointerIcon

// iOS has no resize pointer to offer, and the panes it belongs to exist on Desktop only.
actual val horizontalResizeCursor: PointerIcon = PointerIcon.Default
