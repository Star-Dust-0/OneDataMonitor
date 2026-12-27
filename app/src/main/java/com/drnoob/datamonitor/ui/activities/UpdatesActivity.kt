package com.drnoob.datamonitor.ui.activities

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SeslProgressBar
import com.drnoob.datamonitor.R
import com.drnoob.datamonitor.utils.AppUpdater
import com.drnoob.datamonitor.utils.LocaleHelper
import com.google.android.material.button.MaterialButton
import dev.oneuiproject.oneui.widget.SwitchItemView
import java.util.Locale

class UpdatesActivity : AppCompatActivity(), AppUpdater.Listener {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    private lateinit var statusIcon: ImageView
    private lateinit var checkingSpinner: View
    private lateinit var statusTitle: TextView
    private lateinit var statusSubtitle: TextView
    private lateinit var progressContainer: View
    private lateinit var downloadProgress: SeslProgressBar
    private lateinit var progressPercent: TextView
    private lateinit var progressSize: TextView
    private lateinit var releaseNotes: TextView
    private lateinit var primaryBtn: MaterialButton
    private lateinit var cancelBtn: MaterialButton
    private lateinit var autoSwitch: SwitchItemView

    override fun onCreate(savedInstanceState: Bundle?) {
        MainActivity.setTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_updates)

        val bgColor = resources.getColor(R.color.background, theme)
        com.drnoob.datamonitor.Common.applyOneUiBarBackground(findViewById(R.id.screen_root), bgColor)
        com.drnoob.datamonitor.Common.applyOneUiBackButton(findViewById(R.id.screen_root), this)
        window.statusBarColor = bgColor
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            window.navigationBarColor = bgColor
        }

        statusIcon = findViewById(R.id.update_status_icon)
        checkingSpinner = findViewById(R.id.update_checking_spinner)
        statusTitle = findViewById(R.id.update_status_title)
        statusSubtitle = findViewById(R.id.update_status_subtitle)
        progressContainer = findViewById(R.id.update_progress_container)
        downloadProgress = findViewById(R.id.update_download_progress)
        progressPercent = findViewById(R.id.update_progress_percent)
        progressSize = findViewById(R.id.update_progress_size)
        releaseNotes = findViewById(R.id.update_release_notes)
        primaryBtn = findViewById(R.id.update_primary_btn)
        cancelBtn = findViewById(R.id.update_cancel_btn)
        autoSwitch = findViewById(R.id.update_auto_switch)

        AppUpdater.init(this)

        autoSwitch.isChecked = AppUpdater.isAutoCheckEnabled(this)
        autoSwitch.onCheckedChangedListener = { _, isChecked ->
            AppUpdater.setAutoCheckEnabled(this, isChecked)
        }

        findViewById<View>(R.id.update_open_releases_row).setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdater.RELEASES_PAGE)))
            } catch (_: Throwable) {}
        }

        cancelBtn.setOnClickListener {
            AppUpdater.cancelDownload()
        }

        primaryBtn.setOnClickListener {
            val cs = AppUpdater.checkState
            val ds = AppUpdater.downloadState
            when {
                ds is AppUpdater.DownloadState.Downloading -> {}
                ds is AppUpdater.DownloadState.Ready -> AppUpdater.startDownloadOrInstall(this)
                cs is AppUpdater.CheckState.Available -> AppUpdater.startDownloadOrInstall(this)
                else -> AppUpdater.checkNow(this)
            }
        }

        renderState()
    }

    override fun onStart() {
        super.onStart()
        AppUpdater.addListener(this)
        renderState()
    }

    override fun onStop() {
        super.onStop()
        AppUpdater.removeListener(this)
    }

    override fun onUpdateStateChanged() {
        renderState()
    }

    private fun formatMb(bytes: Long): String = String.format(Locale.US, "%.1f MB", bytes / 1048576.0)

    private fun renderState() {
        val current = AppUpdater.currentVersion(this)
        val cs = AppUpdater.checkState
        val ds = AppUpdater.downloadState

        checkingSpinner.visibility = View.GONE
        statusIcon.visibility = View.VISIBLE
        progressContainer.visibility = View.GONE
        cancelBtn.visibility = View.GONE
        releaseNotes.visibility = View.GONE
        primaryBtn.isEnabled = true

        when (ds) {
            is AppUpdater.DownloadState.Downloading -> {
                statusTitle.text = getString(R.string.updates_downloading)
                statusSubtitle.text = getString(R.string.updates_current_version, current)
                progressContainer.visibility = View.VISIBLE
                if (ds.total > 0) {
                    downloadProgress.isIndeterminate = false
                    downloadProgress.setProgress(ds.percent, true)
                    progressPercent.text = "${ds.percent}%"
                    progressSize.text = "${formatMb(ds.done)} / ${formatMb(ds.total)}"
                } else {
                    downloadProgress.isIndeterminate = true
                    progressPercent.text = "${ds.percent}%"
                    progressSize.text = ""
                }
                primaryBtn.text = getString(R.string.updates_downloading)
                primaryBtn.isEnabled = false
                cancelBtn.visibility = View.VISIBLE
                return
            }
            is AppUpdater.DownloadState.Ready -> {
                statusTitle.text = getString(R.string.updates_ready_title)
                statusSubtitle.text = getString(R.string.updates_ready_subtitle, ds.version)
                primaryBtn.text = getString(R.string.updates_action_install)
                return
            }
            is AppUpdater.DownloadState.Failed -> {
                statusTitle.text = getString(R.string.updates_download_failed)
                statusSubtitle.text = getString(R.string.updates_failed_subtitle)
                primaryBtn.text = getString(R.string.updates_action_retry)
                return
            }
            AppUpdater.DownloadState.Idle -> {}
        }

        when (cs) {
            AppUpdater.CheckState.Checking -> {
                statusIcon.visibility = View.GONE
                checkingSpinner.visibility = View.VISIBLE
                statusTitle.text = getString(R.string.updates_checking)
                statusSubtitle.text = getString(R.string.updates_current_version, current)
                primaryBtn.text = getString(R.string.updates_checking)
                primaryBtn.isEnabled = false
            }
            is AppUpdater.CheckState.Available -> {
                val asset = cs.asset
                val sizeTail = if (asset.size > 0) " · ${formatMb(asset.size)}" else ""
                statusTitle.text = getString(R.string.updates_available_title, asset.version)
                statusSubtitle.text = getString(R.string.updates_current_version, current) + sizeTail
                if (asset.notes.isNotBlank()) {
                    releaseNotes.text = asset.notes
                    releaseNotes.visibility = View.VISIBLE
                }
                primaryBtn.text = getString(R.string.updates_action_download)
            }
            AppUpdater.CheckState.UpToDate -> {
                statusTitle.text = getString(R.string.updates_up_to_date)
                statusSubtitle.text = getString(R.string.updates_current_version, current)
                primaryBtn.text = getString(R.string.updates_action_check)
            }
            AppUpdater.CheckState.Failed -> {
                statusTitle.text = getString(R.string.updates_check_failed)
                statusSubtitle.text = getString(R.string.updates_failed_subtitle)
                primaryBtn.text = getString(R.string.updates_action_retry)
            }
            AppUpdater.CheckState.Idle -> {
                statusTitle.text = getString(R.string.updates_check_title)
                statusSubtitle.text = getString(R.string.updates_current_version, current)
                primaryBtn.text = getString(R.string.updates_action_check)
            }
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}
