package com.riyadm.tellybari

import android.app.Application
import com.riyadm.tellybari.core.ui.AppGraph
import com.riyadm.tellybari.core.ui.AppGraphOwner

class TellyBariApplication : Application(), AppGraphOwner {
    override val graph: AppGraph by lazy { AppContainer(this) }
}
