package com.example.memonow.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.memonow.display.LiveUpdateManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** 「关于」页的轻量 ViewModel：只负责发一条锁屏自检通知。 */
@HiltViewModel
class AboutViewModel @Inject constructor(
    private val live: LiveUpdateManager
) : ViewModel() {
    fun sendTestNotification() = live.showTest()
}
