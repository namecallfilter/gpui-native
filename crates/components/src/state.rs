// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/StateTokens.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Ripple.kt`.
//
// Copyright 2021 The Android Open Source Project
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

//! The state layers that components draw over themselves while they are interacted with.

use gpui::Hsla;

/// The opacity of the state layer over a component while it is pressed.
const PRESSED_STATE_LAYER_OPACITY: f32 = 0.1;

/// The ripple over a component whose content is `content`: the content color at the opacity of
/// the pressed state layer, as Compose's ripple is from Android 9 on.
pub(crate) fn ripple(content: Hsla) -> Hsla {
	content.alpha(PRESSED_STATE_LAYER_OPACITY)
}
