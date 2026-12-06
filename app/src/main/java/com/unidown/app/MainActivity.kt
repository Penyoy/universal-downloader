package com.unidown.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.commitNow
import com.unidown.app.databinding.ActivityMainBinding
import com.unidown.app.ui.about.AboutFragment
import com.unidown.app.ui.download.DownloadFragment
import com.unidown.app.ui.recent.RecentFragment
import com.unidown.app.util.UrlUtils

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private var currentTab = TAB_DOWNLOAD
    private var pendingUrl: String? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val storagePermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        configureSystemBars()

        currentTab = savedInstanceState?.getInt(KEY_TAB, TAB_DOWNLOAD) ?: TAB_DOWNLOAD
        ensureFragments()
        selectTab(currentTab)
        handleIntent(intent)

        binding.navDownload.setOnClickListener { selectTab(TAB_DOWNLOAD) }
        binding.navRecent.setOnClickListener { selectTab(TAB_RECENT) }
        binding.navAbout.setOnClickListener { selectTab(TAB_ABOUT) }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentTab != TAB_DOWNLOAD) {
                    selectTab(TAB_DOWNLOAD)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(KEY_TAB, currentTab)
        super.onSaveInstanceState(outState)
    }

    fun selectDownloadTab() {
        selectTab(TAB_DOWNLOAD)
    }

    fun selectRecentTab() {
        selectTab(TAB_RECENT)
    }

    fun requestDownloadPermissions() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun selectTab(index: Int) {
        if (index !in 0..2) return
        val tags = arrayOf(TAG_DOWNLOAD, TAG_RECENT, TAG_ABOUT)
        supportFragmentManager.commitNow {
            tags.forEachIndexed { i, tag ->
                val fragment = supportFragmentManager.findFragmentByTag(tag)
                if (fragment != null) {
                    if (i == index) show(fragment) else hide(fragment)
                }
            }
        }
        currentTab = index
        binding.navDownload.isSelected = index == TAB_DOWNLOAD
        binding.navRecent.isSelected = index == TAB_RECENT
        binding.navAbout.isSelected = index == TAB_ABOUT
        if (index == TAB_RECENT) {
            (supportFragmentManager.findFragmentByTag(TAG_RECENT) as? RecentFragment)?.refresh()
        }
    }

    private fun ensureFragments() {
        val manager = supportFragmentManager
        if (manager.findFragmentByTag(TAG_DOWNLOAD) == null) {
            manager.commitNow { add(R.id.fragmentContainer, DownloadFragment(), TAG_DOWNLOAD) }
        }
        if (manager.findFragmentByTag(TAG_RECENT) == null) {
            manager.commitNow { add(R.id.fragmentContainer, RecentFragment(), TAG_RECENT) }
        }
        if (manager.findFragmentByTag(TAG_ABOUT) == null) {
            manager.commitNow { add(R.id.fragmentContainer, AboutFragment(), TAG_ABOUT) }
        }
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val raw = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        } ?: return
        val url = UrlUtils.extractSupportedUrl(raw)
        if (url == null) {
            if (UrlUtils.extractUrl(raw) != null) {
                Toast.makeText(this, R.string.link_unsupported, Toast.LENGTH_LONG).show()
            }
            return
        }
        if (!UrlUtils.isSupported(url)) {
            Toast.makeText(this, R.string.link_unsupported, Toast.LENGTH_LONG).show()
            return
        }
        pendingUrl = url
        selectTab(TAB_DOWNLOAD)
        (supportFragmentManager.findFragmentByTag(TAG_DOWNLOAD) as? DownloadFragment)
            ?.prefill(url)
        pendingUrl = null
    }

    private fun configureSystemBars() {
        window.statusBarColor = ContextCompat.getColor(this, R.color.bg)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            window.navigationBarColor = ContextCompat.getColor(this, R.color.bg)
            controller.isAppearanceLightNavigationBars = true
        } else {
            window.navigationBarColor = ContextCompat.getColor(this, R.color.text_primary)
        }
    }

    companion object {
        private const val KEY_TAB = "current_tab"
        private const val TAB_DOWNLOAD = 0
        private const val TAB_RECENT = 1
        private const val TAB_ABOUT = 2
        private const val TAG_DOWNLOAD = "tab_download"
        private const val TAG_RECENT = "tab_recent"
        private const val TAG_ABOUT = "tab_about"
    }
}
