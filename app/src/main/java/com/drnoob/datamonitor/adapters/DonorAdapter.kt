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

package com.drnoob.datamonitor.adapters

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.drnoob.datamonitor.R
import com.drnoob.datamonitor.adapters.data.DonorModel
import com.google.android.material.imageview.ShapeableImageView
import kotlin.properties.Delegates

class DonorAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder> {
    companion object {
        const val VIEW_TYPE_NORMAL: Int = 0
        const val VIEW_TYPE_FEATURED: Int = 1
        const val VIEW_TYPE_NORMAL_LOADING: Int = 2
        const val VIEW_TYPE_FEATURED_LOADING: Int = 3
    }

    private var donors: List<DonorModel> = emptyList()
    private lateinit var context: Context
    private var viewType by Delegates.notNull<Int>()

    constructor(donors: List<DonorModel>, context: Context) {
        this.donors = donors
        this.context = context
        this.viewType = VIEW_TYPE_NORMAL
    }

    constructor(donors: List<DonorModel>, context: Context, viewType: Int) {
        this.donors = donors
        this.context = context
        this.viewType = viewType
    }

    constructor()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (this.viewType) {
            VIEW_TYPE_NORMAL -> DonorViewHolder(
                inflater.inflate(R.layout.wall_of_thanks_item, parent, false)
            )
            VIEW_TYPE_NORMAL_LOADING -> DonorViewHolder(
                inflater.inflate(R.layout.wall_of_thanks_item_loading, parent, false)
            ).also { startSkeletonPulse(it.itemView) }
            VIEW_TYPE_FEATURED -> FeaturedDonorViewHolder(
                inflater.inflate(R.layout.wall_of_thanks_featured_item, parent, false)
            )
            VIEW_TYPE_FEATURED_LOADING -> FeaturedDonorViewHolder(
                inflater.inflate(R.layout.wall_of_thanks_featured_item_loading, parent, false)
            ).also { startSkeletonPulse(it.itemView) }
            else -> DonorViewHolder(
                inflater.inflate(R.layout.wall_of_thanks_item, parent, false)
            )
        }
    }

    private fun startSkeletonPulse(view: View) {
        val animator = ObjectAnimator.ofFloat(view, View.ALPHA, 1f, 0.45f).apply {
            duration = 750
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
        }
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (!animator.isStarted) {
                    animator.start()
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                animator.cancel()
                v.alpha = 1f
            }
        })
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (donors.isEmpty()) return
        if (viewType == VIEW_TYPE_NORMAL) {
            val realPosition = position % donors.size
            holder as DonorViewHolder
            Glide.with(context).load(donors[realPosition].photoURL)
                .placeholder(R.drawable.ic_donor_placeholder)
                .centerCrop()
                .into(holder.icon)
            holder.title.text = donors[realPosition].name
        } else if (viewType == VIEW_TYPE_FEATURED) {
            val realPosition = position % donors.size
            holder as FeaturedDonorViewHolder
            Glide.with(context).load(donors[realPosition].photoURL)
                .placeholder(R.drawable.ic_donor_placeholder)
                .centerCrop()
                .into(holder.icon)
            holder.title.text = donors[realPosition].name
            holder.title.isSelected = true
        }
    }

    override fun getItemCount(): Int {
        return when (viewType) {
            VIEW_TYPE_NORMAL -> if (donors.isEmpty()) 0 else Int.MAX_VALUE
            VIEW_TYPE_FEATURED -> minOf(3, donors.size)
            VIEW_TYPE_NORMAL_LOADING -> 5
            VIEW_TYPE_FEATURED_LOADING -> 3
            else -> 0
        }
    }

    class DonorViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val icon: ShapeableImageView = itemView.findViewById(R.id.donor_image)
        val title: TextView = itemView.findViewById(R.id.donor_title)
    }

    class FeaturedDonorViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val icon: ShapeableImageView = itemView.findViewById(R.id.donor_image)
        val title: TextView = itemView.findViewById(R.id.donor_title)
    }
}