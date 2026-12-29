/*
 * Copyright (C) 2021 Dr.NooB
 *
 * This file is a part of Data Monitor <https://github.com/itsdrnoob/DataMonitor>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.drnoob.datamonitor.ui.activities

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.animation.Interpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.android.volley.DefaultRetryPolicy
import com.android.volley.Request
import com.android.volley.toolbox.StringRequest
import com.android.volley.toolbox.Volley
import com.drnoob.datamonitor.Common
import com.drnoob.datamonitor.Common.dismissOnClick
import com.drnoob.datamonitor.R
import com.drnoob.datamonitor.adapters.DonorAdapter
import com.drnoob.datamonitor.adapters.data.DonorModel
import com.drnoob.datamonitor.core.Values.DONATE_FRAGMENT
import com.drnoob.datamonitor.core.Values.GENERAL_FRAGMENT_ID
import com.drnoob.datamonitor.core.Values.WALL_OF_THANKS_ALL_DONORS
import com.drnoob.datamonitor.core.Values.WALL_OF_THANKS_FEATURED_DONORS
import com.drnoob.datamonitor.core.Values.WALL_OF_THANKS_LAST_UPDATE
import com.drnoob.datamonitor.databinding.ActivityWallOfThanksBinding
import com.drnoob.datamonitor.utils.SharedPreferences
import com.drnoob.datamonitor.utils.LocaleHelper
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import android.widget.Toast
import android.content.Context
import dev.oneuiproject.oneui.widget.SemToast


class WallOfThanksActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }
    companion object {
        private val TAG = WallOfThanksActivity::class.simpleName
    }
    lateinit var binding: ActivityWallOfThanksBinding

    val duration = 120L
    val pixelsToMove = 45
    private var mHandler = Handler(Looper.getMainLooper())
    private val SCROLLING_RUNNABLE: Runnable = object : Runnable {
        override fun run() {
            isListInMotion = true
            binding.allDonorsList.smoothScrollBy(pixelsToMove, 0, UniformSpeedInterpolator())
            mHandler.postDelayed(this, duration)
        }
    }
    private var isListInMotion = false
    private var isDataRefreshing = false
    private var requestQueue: com.android.volley.RequestQueue? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        binding = ActivityWallOfThanksBinding.inflate(layoutInflater)
        super.onCreate(savedInstanceState)
        // The bar owns the system bar insets (app:handleInsets="true") and the back
        // button, so the window no longer draws into the cutout and nothing is padded
        // from the navigation bar height by hand.
        val bgColor = resources.getColor(R.color.background, theme)
        Common.applyOneUiBarBackground(binding.wallRoot, bgColor)
        Common.applyOneUiBackButton(binding.wallRoot, this)
        window.statusBarColor = bgColor
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            window.navigationBarColor = bgColor
        }
        setContentView(binding.root)

        initialiseLayout()
        refreshData(false)

        /*
        Listen to recyclerView scroll state to see if user is scrolling the recyclerView.
        Remove autoScroll handler during user scroll and attach it back when its idle.
         */
        binding.allDonorsList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                val lastItem: Int = (binding.allDonorsList.layoutManager as LinearLayoutManager)
                    .findLastCompletelyVisibleItemPosition()
                if (lastItem == (binding.allDonorsList.layoutManager as LinearLayoutManager)
                        .itemCount - 1) {
                    mHandler.removeCallbacks(SCROLLING_RUNNABLE)
                    isListInMotion = false
                    mHandler.post {
                        val adapter = recyclerView.adapter as DonorAdapter
                        recyclerView.adapter = null
                        recyclerView.adapter = adapter
                        mHandler.postDelayed(SCROLLING_RUNNABLE, 0)
                    }
                }
            }

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                super.onScrollStateChanged(recyclerView, newState)
                when (newState) {
                    RecyclerView.SCROLL_STATE_IDLE -> {
                        mHandler.postDelayed(SCROLLING_RUNNABLE, 100)
                    }
                    RecyclerView.SCROLL_STATE_DRAGGING, RecyclerView.SCROLL_STATE_SETTLING -> {
                        mHandler.removeCallbacks(SCROLLING_RUNNABLE)
                        isListInMotion = false
                    }
                }
            }
        })

//        mHandler.postDelayed(SCROLLING_RUNNABLE, 500)


        binding.donate.setOnClickListener {
            startActivity(Intent(this, ContainerActivity::class.java)
                .putExtra(GENERAL_FRAGMENT_ID, DONATE_FRAGMENT))
        }

        binding.donate.setOnLongClickListener {
            refreshData(true)
            true
        }

        binding.wallRetry.setOnClickListener {
            binding.wallError.visibility = View.GONE
            binding.scrollView.visibility = View.VISIBLE
            refreshData(true)
        }

        binding.learnMore.setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.wall_of_thanks_about))))
        }
    }

    /*
     * The auto-scroll runnable reschedules itself on mHandler for as long as the page is open.
     * Clearing its callbacks in onPause is what stops it: without this the activity kept the main
     * thread scrolling after the user left the page, and the activity leaked with it.
     */
    override fun onPause() {
        super.onPause()
        mHandler.removeCallbacksAndMessages(null)
        isListInMotion = false
    }

    override fun onResume() {
        super.onResume()
        if (!isDataRefreshing && !isListInMotion && (binding.allDonorsList.adapter?.itemCount ?: 0) > 0) {
            mHandler.postDelayed(SCROLLING_RUNNABLE, 500)
        }
    }

    override fun onDestroy() {
        mHandler.removeCallbacksAndMessages(null)
        requestQueue?.stop()
        requestQueue = null
        super.onDestroy()
    }

    /** The page shows this instead of the donor rows when there is nothing to show. */
    private fun showLoadError() {
        isDataRefreshing = false
        binding.wallError.visibility = View.VISIBLE
        binding.scrollView.visibility = View.GONE
    }

    private fun refreshData(shouldForceRefresh: Boolean) {
        /*
        For convenience, data is refreshed only once in 30 minutes.
        The last updated time is saved and checked before refreshing.
         */
        isDataRefreshing = true
        val lastUpdate = SharedPreferences.getUserPrefs(this).getLong(WALL_OF_THANKS_LAST_UPDATE, 0L)
        val now = System.currentTimeMillis()
        val gson = Gson()
        val type = TypeToken.getParameterized(List::class.java, DonorModel::class.java).type

        if (shouldForceRefresh ||
            lastUpdate == 0L ||
            now - lastUpdate > (30 * 60 * 1000).toLong()) {
            val queue = requestQueue ?: Volley.newRequestQueue(applicationContext).also { requestQueue = it }
            val request = StringRequest(
                Request.Method.GET,
                getString(R.string.wall_of_thanks_api),
                { response ->
                    try {
                        val jsonObject = JSONObject(response)

                        val donorsJson = jsonObject.get("donors")
                        val featuredDonorsJson = jsonObject.get("featuredDonors")

                        val donorsArray = JSONArray(donorsJson.toString())
                        val featuredDonorsArray = JSONArray(featuredDonorsJson.toString())

                        val allDonorsList = mutableListOf<DonorModel>()
                        val featuredDonorsList = mutableListOf<DonorModel>()

                        for (i in 0 until donorsArray.length()) {
                            val donor = donorsArray.getJSONObject(i)
                            allDonorsList.add(DonorModel(donor.getString("name"),
                                donor.getString("photoURL")))
                        }

                        for (i in 0 until featuredDonorsArray.length()) {
                            val donor = featuredDonorsArray.getJSONObject(i)
                            featuredDonorsList.add(DonorModel(donor.getString("name"),
                                donor.getString("photoURL")))
                        }

                        refreshList(featuredDonorsList, allDonorsList, true)

                        val featuredJsonData = gson.toJson(featuredDonorsList, type)
                        val allJsonData = gson.toJson(allDonorsList, type)
                        SharedPreferences.getAppPrefs(this).edit()
                            .putString(WALL_OF_THANKS_ALL_DONORS, allJsonData)
                            .putString(WALL_OF_THANKS_FEATURED_DONORS, featuredJsonData)
                            .apply()
                        SharedPreferences.getUserPrefs(this).edit()
                            .putLong(WALL_OF_THANKS_LAST_UPDATE, System.currentTimeMillis())
                            .apply()

                    }
                    catch (e: Exception) {
                        e.printStackTrace()
                        SemToast.makeText(this, getString(R.string.error_data_fetch_failed), Toast.LENGTH_LONG).show()
                    }
                },
                { error ->
                    Log.e(TAG, "refreshData error: ${error.networkResponse}")
                    if (!SharedPreferences.getAppPrefs(this)
                            .getString(WALL_OF_THANKS_ALL_DONORS, null).isNullOrBlank() &&
                        !SharedPreferences.getAppPrefs(this)
                            .getString(WALL_OF_THANKS_FEATURED_DONORS, null).isNullOrBlank()) {
                        val allDonors = SharedPreferences.getAppPrefs(this)
                            .getString(WALL_OF_THANKS_ALL_DONORS, null)
                        val featuredDonors = SharedPreferences.getAppPrefs(this)
                            .getString(WALL_OF_THANKS_FEATURED_DONORS, null)

                        val allDonorsList = mutableListOf<DonorModel>()
                        val featuredDonorsList = mutableListOf<DonorModel>()

                        if (!allDonors.isNullOrEmpty()) {
                            allDonorsList.addAll(gson.fromJson(allDonors, type))
                        }

                        if (!featuredDonors.isNullOrEmpty()) {
                            featuredDonorsList.addAll(gson.fromJson(featuredDonors, type))
                        }

                        refreshList(featuredDonorsList, allDonorsList, false)
                    }
                    var errorCode = 0
                    try {
                        errorCode = error.networkResponse.statusCode
                    }
                    catch (e: Exception) {
                        e.printStackTrace()
                    }
                    val errorMessage: String = if (errorCode == 429) {
                        String(error.networkResponse.data, StandardCharsets.UTF_8)
                    }
                    else {
                        getString(R.string.error_data_fetch_failed)
                    }
                    SemToast.makeText(this, errorMessage, Toast.LENGTH_LONG).show()
                    // Nothing cached to fall back on: say so in the page instead of leaving the
                    // skeleton rows running for ever.
                    if (SharedPreferences.getAppPrefs(this)
                            .getString(WALL_OF_THANKS_ALL_DONORS, null).isNullOrBlank()) {
                        showLoadError()
                    }
                }
            )
            queue.add(request).retryPolicy = DefaultRetryPolicy(0, 0,
                DefaultRetryPolicy.DEFAULT_BACKOFF_MULT)

        }
        else {
            val allDonors = SharedPreferences.getAppPrefs(this)
                .getString(WALL_OF_THANKS_ALL_DONORS, null)
            val featuredDonors = SharedPreferences.getAppPrefs(this)
                .getString(WALL_OF_THANKS_FEATURED_DONORS, null)

            val allDonorsList = mutableListOf<DonorModel>()
            val featuredDonorsList = mutableListOf<DonorModel>()

            if (!allDonors.isNullOrEmpty()) {
                allDonorsList.addAll(gson.fromJson(allDonors, type))
            }

            if (!featuredDonors.isNullOrEmpty()) {
                featuredDonorsList.addAll(gson.fromJson(featuredDonors, type))
            }

            refreshList(featuredDonorsList, allDonorsList, false)
        }
    }

    private fun refreshList(featuredDonorsList: MutableList<DonorModel>,
                            allDonorsList: MutableList<DonorModel>, isUpdatedData: Boolean) {
        binding.wallError.visibility = View.GONE
        binding.scrollView.visibility = View.VISIBLE
        if (isUpdatedData) {
            binding.topDonorsList.animate()
                .alpha(0f)
                .setDuration(200)
                .withEndAction {
                    binding.topDonorsList.adapter = DonorAdapter(featuredDonorsList, this, DonorAdapter.VIEW_TYPE_FEATURED)

                    binding.topDonorsList.animate()
                        .alpha(1f)
                        .setDuration(200)
                        .start()
                }
                .start()

            binding.allDonorsList.animate()
                .alpha(0f)
                .setDuration(200)
                .withEndAction {
                    binding.allDonorsList.adapter = DonorAdapter(allDonorsList, this, DonorAdapter.VIEW_TYPE_NORMAL)

                    binding.allDonorsList.animate()
                        .alpha(1f)
                        .setDuration(200)
                        .withEndAction {
                            // Start the scroll after 500 millis
                            mHandler.postDelayed(SCROLLING_RUNNABLE, 500)
                            isDataRefreshing = false
                        }
                        .start()
                }
                .start()
        }
        else {
            binding.topDonorsList.adapter = DonorAdapter(featuredDonorsList, this, DonorAdapter.VIEW_TYPE_FEATURED)
            binding.allDonorsList.adapter = DonorAdapter(allDonorsList, this, DonorAdapter.VIEW_TYPE_NORMAL)
            isDataRefreshing = false
            if (allDonorsList.isNotEmpty()) {
                mHandler.postDelayed(SCROLLING_RUNNABLE, 500)
            }
        }

    }

    private fun initialiseLayout() {
        // The donate button is a fixed 16dp above the bottom of the content area, which the
        // ToolbarLayout has already inset for the navigation bar.

//        fadeInView(binding.scrollView)

        binding.topDonorsList.layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        binding.allDonorsList.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)

        binding.topDonorsList.adapter = DonorAdapter(ArrayList(), this, DonorAdapter.VIEW_TYPE_FEATURED_LOADING)
        binding.allDonorsList.adapter = DonorAdapter(ArrayList(), this, DonorAdapter.VIEW_TYPE_NORMAL_LOADING)
        binding.allDonorsList.suppressLayout(true)

    }

    private fun fadeInView(view: View) {
        view.animate()
            .translationYBy(200f)
            .setDuration(0)
            .alpha(0f)
            .setListener(object: AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    super.onAnimationEnd(animation)
                    view.animate()
                        .translationY(0f)
                        .setDuration(500)
                        .alpha(1f)
                        .start()
                }
            })
            .start()
    }

    private class UniformSpeedInterpolator : Interpolator {
        override fun getInterpolation(input: Float): Float {
            return input
        }
    }
}