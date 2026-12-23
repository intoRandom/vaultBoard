/*
 * Copyright (C) 2014 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.inputmethod.latin;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.android.inputmethod.keyboard.KeyboardLayoutSet;

/**
 * Restores the additional subtypes after an update (the system clears them) and drops the
 * keyboard cache when the system locale changes.
 *
 * vaultBoard: upstream also managed a launcher icon and downloads, and killed the process when this
 * keyboard wasn't the current one, which would have closed the whole app.
 */
public final class SystemBroadcastReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(final Context context, final Intent intent) {
        final String intentAction = intent.getAction();
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intentAction)) {
            RichInputMethodManager.init(context);
            final RichInputMethodManager richImm = RichInputMethodManager.getInstance();
            richImm.setAdditionalInputMethodSubtypes(richImm.getAdditionalSubtypes());
        } else if (Intent.ACTION_LOCALE_CHANGED.equals(intentAction)) {
            KeyboardLayoutSet.onSystemLocaleChanged();
        }
    }
}
