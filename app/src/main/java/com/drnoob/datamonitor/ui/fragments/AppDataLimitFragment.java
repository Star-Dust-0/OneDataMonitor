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

package com.drnoob.datamonitor.ui.fragments;

import static com.drnoob.datamonitor.Common.dismissOnClick;

import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import dev.oneuiproject.oneui.widget.SemToast;

import androidx.annotation.NonNull;
import androidx.core.view.MenuProvider;
import androidx.annotation.Nullable;
import androidx.lifecycle.Lifecycle;
import androidx.cardview.widget.CardView;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.adapters.AppDataLimitAdapter;
import com.drnoob.datamonitor.adapters.data.AppDataUsageModel;
import com.drnoob.datamonitor.core.task.DatabaseHandler;
import com.drnoob.datamonitor.ui.widget.OneUiSheet;
import com.drnoob.datamonitor.utils.AppDataUsageMonitor;
import com.drnoob.datamonitor.utils.SharedPreferences;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.tabs.TabItem;
import com.google.android.material.tabs.TabLayout;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class AppDataLimitFragment extends Fragment {
    private static final String TAG = AppDataLimitFragment.class.getSimpleName();
    private List<AppDataUsageModel> mList = new ArrayList<>();
    private List<AppDataUsageModel> mAppsList = new ArrayList<>();
    private List<AppDataUsageModel> mSystemAppsList = new ArrayList<>();
    private List<AppDataUsageModel> list = new ArrayList<>();
    private List<AppDataUsageModel> toRemoveList = new ArrayList<>();
    private RecyclerView mAppsView;
    private EditText mDataLimit;
    private TabLayout mDataType;
    private TabItem mDataTypeMB, mDataTypeGB;
    private FrameLayout mDeleteComfirm;
    private ItemTouchHelper itemTouchHelper;
    // SeslProgressBar (the library's spinner) extends View, not ProgressBar, so the field is a View.
    private View mProgress;
    AppDataLimitAdapter mAdapter;
    AppDataLimitAdapter adapter;
    AppDataLimitAdapter searchAdapter;
    RecyclerView mListView;
    View mEmptyList;
    /** The add action now lives in the bar; this is the click the menu item replays. */
    private View.OnClickListener mAddAppClickListener;
    LoadAppsData loadAppsData = new LoadAppsData();
    /** The swipe row's own timers. Cleared in onDestroyView so a dismissed row cannot post to a dead view. */
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    Type type = TypeToken.getParameterized(List.class, AppDataUsageModel.class).getType();

    @Override
    public void onCreate(@Nullable @org.jetbrains.annotations.Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull @NotNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_app_data_limit, container, false);

        mListView = view.findViewById(R.id.list);
        mEmptyList = view.findViewById(R.id.app_data_limit_empty_list);
        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
                menuInflater.inflate(R.menu.app_data_limit_menu, menu);
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem menuItem) {
                if (menuItem.getItemId() == R.id.menu_add_app) {
                    if (mAddAppClickListener != null) {
                        mAddAppClickListener.onClick(requireView());
                    }
                    return true;
                }
                return false;
            }
        }, requireActivity(), Lifecycle.State.RESUMED);
        mDeleteComfirm = view.findViewById(R.id.delete_confirm);
        mProgress = view.findViewById(R.id.load_apps_progress);

        itemTouchHelper = null;

        DatabaseHandler handler = DatabaseHandler.getInstance(requireContext());
        try {
            if (handler.getUsageList() != null && handler.getUsageList().size() > 0) {
                list = handler.getUsageList();
            }
//            else if (handler.getUsageList() != null && handler.getUsageList().size() > 0) {
//                list = handler.getUsageList();
//            }
            else {
                GetInstalledApplications getInstalledApplications = new GetInstalledApplications();
                getInstalledApplications.execute();
            }
        }
        catch (Exception e) {
            e.printStackTrace();
        }

        if (mList.size() < 1) {
            loadAppsData.execute();
        }
        else {
            mProgress.setVisibility(View.GONE);
        }

//        for (int i = 0; i <= 20; i++) {
//            AppDataUsageModel model1 = new AppDataUsageModel();
//            model1.setAppName("Data Monitor");
//            model1.setPackageName("com.drnoob.datamonitor");
//            model1.setIsAppsList(false);
//            mList.add(model1);
//        }

        mAdapter = new AppDataLimitAdapter(mList, getContext());

        mListView.setAdapter(mAdapter);
        mListView.setLayoutManager(new LinearLayoutManager(getContext()));
        mListView.addItemDecoration(oneUiDivider(requireContext()));

        // With no limits yet the list is an empty card: a rounded rectangle with nothing in it
        // under the title. Show the empty state instead of the bare card.
        if (mList.isEmpty()) {
            mListView.setVisibility(View.GONE);
            mEmptyList.setVisibility(View.VISIBLE);
        }

        mListView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull @NotNull RecyclerView recyclerView, int dx, int dy) {
                if (dy != 0) {
                    if (mDeleteComfirm.getVisibility() == View.VISIBLE) {
                        mDeleteComfirm.setVisibility(View.GONE);
                    }
                }
                super.onScrolled(recyclerView, dx, dy);
            }
        });

        startMonitorIfNeeded();

        ItemTouchHelper.SimpleCallback simpleCallback = new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            Drawable background;
            Drawable xMark;
            int xMarkMargin;
            boolean initiated;
            Boolean vibrate = true;
            Boolean isSwipable = true;
            Boolean isUndoSheetShowing = false;
            Float oldDx = 0F;
            private Paint paint = new Paint();
//            Boolean isCurrentlyActive = false;

            private void init() {
                background = new ColorDrawable(Color.RED);
                xMark = ContextCompat.getDrawable(getContext(), R.drawable.ic_baseline_close_24);
                xMark.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_ATOP);
                xMarkMargin = (int) getContext().getResources().getDimension(R.dimen.margin_small);
                initiated = true;
            }

            @Override
            public boolean onMove(@NonNull @NotNull RecyclerView recyclerView, @NonNull @NotNull RecyclerView.ViewHolder viewHolder, @NonNull @NotNull RecyclerView.ViewHolder target) {
                SemToast.makeText(getContext(), "on Move", Toast.LENGTH_SHORT).show();
                return false;
            }

            @Override
            public void onSwiped(@NonNull @NotNull RecyclerView.ViewHolder viewHolder, int direction) {
                Log.e(TAG, "onSwiped: " + direction);
                vibrate = true;
                isSwipable = false;
                isUndoSheetShowing = true;
                oldDx = 0F;
                final int position = viewHolder.getAdapterPosition();
                final AppDataUsageModel swipedModel = mList.get(position);
                final boolean[] undoPressed = {false};

                mList.remove(position);
                mAdapter.notifyItemRemoved(position);
                mainHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (!isAdded() || getView() == null) {
                            return;
                        }
                        mDeleteComfirm.setVisibility(View.GONE);
                        isSwipable = true;
                    }
                }, 500);
                toRemoveList.add(swipedModel);

                UndoSwipeSheet sheet = new UndoSwipeSheet();
                sheet.setMessage(swipedModel.getAppName() + " has been removed from list");
                sheet.setListener(new UndoSwipeSheet.Listener() {
                    @Override
                    public void onUndo() {
                        undoPressed[0] = true;
                        mListView.getAdapter().notifyItemChanged(position);
                        mList.add(position, swipedModel);
                        mAdapter.notifyItemInserted(position);
                        mListView.scrollToPosition(position);
                        if (mEmptyList.getVisibility() == View.VISIBLE) {
                            mEmptyList.setVisibility(View.GONE);
                        }
                    }

                    @Override
                    public void onDismissed() {
                        isUndoSheetShowing = false;
                        if (!undoPressed[0]) {
                            toRemoveList.add(swipedModel);
                            Context ctx = getContext();
                            if (ctx == null) {
                                return;
                            }
                            try {
                                SharedPreferences.getAppDataLimitPrefs(ctx).edit().remove(swipedModel.getPackageName()).apply();
                            }
                            catch (Exception e) {
                                e.printStackTrace();
                            }
                        }
                        else {
                            toRemoveList.remove(swipedModel);
                        }

                        // Persist the visible list after either delete confirmation or undo.
                        // Otherwise the monitor keeps a stale package list after the last item
                        // is removed and continues scheduling empty checks.
                        String monitorAppsList = new Gson().toJson(mList, type);
                        SharedPreferences.getAppDataLimitPrefs(getContext()).edit()
                                .putString("monitor_apps_list", monitorAppsList).apply();
                        startMonitorIfNeeded();

                        mainHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                if (!isAdded() || getView() == null) {
                                    return;
                                }
                                if (mList.size() < 1) {
                                    mEmptyList.setVisibility(View.VISIBLE);
                                }
                            }
                        }, 100);
                    }
                });
                sheet.show(getChildFragmentManager(), "undo_swipe");
            }

            @Override
            public int getMovementFlags(@NonNull @NotNull RecyclerView recyclerView, @NonNull @NotNull RecyclerView.ViewHolder viewHolder) {
                if (isSwipable) {
                    return super.getMovementFlags(recyclerView, viewHolder);
                }
                else {
                    return 0;
                }
            }

            @Override
            public void onChildDraw(@NonNull @NotNull Canvas c, @NonNull @NotNull RecyclerView recyclerView, @NonNull @NotNull RecyclerView.ViewHolder viewHolder, float dX, float dY, int actionState, boolean isCurrentlyActive) {
//                isCurrentlyActive = true;
                View itemView = viewHolder.itemView;
                mListView.setBackgroundColor(Color.TRANSPARENT);
                mDeleteComfirm.setY(itemView.getTop());

//                Log.e(TAG, "onChildDraw: " + itemView.getTranslationX() + " " + dX );
//
//                TextView delete = mDeleteComfirm.findViewById(R.id.delete);
//                TextView undo = mDeleteComfirm.findViewById(R.id.undo);
                ImageView imageView = mDeleteComfirm.findViewById(R.id.img_delete);

                imageView.setTranslationX(dX / 5);
//                imageView.animate().scaleXBy(dX / 5).scaleYBy(dX / 5);
//                imageView.setScaleY(dX * 0.02f);

//                DisplayMetrics metrics = new DisplayMetrics();
//                getActivity().getWindowManager().getDefaultDisplay().getMetrics(metrics);
//                if (Math.abs(new Float(dX).intValue()) == (metrics.widthPixels - 100) / 2) {
////                        Toast.makeText(getContext(), "f", Toast.LENGTH_SHORT).show();
//                    Log.e(TAG, "onChildDraw: "  );
//                }
//
                if (isCurrentlyActive) {
//                    mDeleteComfirm.setAlpha(1);
                    mDeleteComfirm.setVisibility(View.VISIBLE);

                    if (Math.abs(new Float(dX).intValue()) >= (c.getWidth() / 2)) {
                        Log.e(TAG, "onChildDraw: " + dX + "  " + oldDx );
                        if (dX < oldDx) {
                            // Sliding back
//                            vibrate = true;
                        }
                        imageView.setImageDrawable(getResources().getDrawable(R.drawable.ic_baseline_delete_24, null));
//                        if (vibrate) {
//                            oldDx = dX;
//                            Vibrator vibrator = (Vibrator) getActivity().getSystemService(Context.VIBRATOR_SERVICE);
//                            long[] VIBRATE_PATTERN = {20};
//                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
//                                vibrator.vibrate(VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE));
//                            }
//                            else {
//                                vibrator.vibrate(VIBRATE_PATTERN, 0);
//                            }
//                            vibrate = false;
//                        }

                    }
                    else if (Math.abs(new Float(dX).intValue()) <= (c.getWidth() / 2) - 50) {
                        imageView.setImageDrawable(getResources().getDrawable(R.drawable.ic_trail_arrow_left, null));
                        if (dX > oldDx) {
                            // Sliding back
//                            vibrate = true;
                        }
                        imageView.setImageDrawable(getResources().getDrawable(R.drawable.ic_trail_arrow_left, null));
//                        if (vibrate) {
//                            oldDx = dX;
//                            Vibrator vibrator = (Vibrator) getActivity().getSystemService(Context.VIBRATOR_SERVICE);
//                            long[] VIBRATE_PATTERN = {20};
//                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
//                                vibrator.vibrate(VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE));
//                            }
//                            else {
//                                vibrator.vibrate(VIBRATE_PATTERN, 0);
//                            }
//                            vibrate = false;
//                        }
                    }

                    if (Math.abs(new Float(dX).intValue()) >= (c.getWidth()) / 2) {
//                        Toast.makeText(getContext(), "f", Toast.LENGTH_SHORT).show();
//                        Log.e(TAG, "onChildDraw: "  );
                        if (oldDx == 0F) {
                            Vibrator vibrator = (Vibrator) getActivity().getSystemService(Context.VIBRATOR_SERVICE);
                            long[] VIBRATE_PATTERN = {20};
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                vibrator.vibrate(VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE));
                            }
                            else {
                                vibrator.vibrate(VIBRATE_PATTERN, 0);
                            }
                            vibrate = false;
                            oldDx = dX * -1;
                        }

                    }

//                        if (Math.abs(new Float(dX).intValue()) <= (c.getWidth() / 2) - 50) {
//                                Vibrator vibrator = (Vibrator) getActivity().getSystemService(Context.VIBRATOR_SERVICE);
//                                long[] VIBRATE_PATTERN = {20};
//                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
//                                vibrator.vibrate(VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE));
//                            }
//                            else {
//                                vibrator.vibrate(VIBRATE_PATTERN, 0);
//                            }
//                            vibrate = true;
//                        }

                    if (Math.abs(new Float(dX).intValue()) <= (c.getWidth() / 2) - 50) {
                        Log.e(TAG, "onChildDraw: " + dX + " " + oldDx );
                        if ((dX * -1) < oldDx) {
                            Vibrator vibrator = (Vibrator) getActivity().getSystemService(Context.VIBRATOR_SERVICE);
                            long[] VIBRATE_PATTERN = {20};
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                vibrator.vibrate(VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE));
                            }
                            else {
                                vibrator.vibrate(VIBRATE_PATTERN, 0);
                            }
                            vibrate = false;
                            oldDx = 0F;
                        }
                    }


//                    imageView.animate().scaleX(1.5f);
//                    imageView.animate().scaleY(1.5f);
                }
                else {
                    if (dX == 0) {
                        oldDx = 0F;
                        mDeleteComfirm.setVisibility(View.GONE);
                        vibrate = true;
                    }

                }
//
//                imageView.setOnClickListener(new View.OnClickListener() {
//                    @Override
//                    public void onClick(View v) {
//                        Toast.makeText(getContext(), "f", Toast.LENGTH_SHORT).show();
//                    }
//                });

//
//                // not sure why, but this method get's called for viewholder that are already swiped away
//                if (viewHolder.getAdapterPosition() == -1) {
//                    // not interested in those
//                    return;
//                }
//
//                if (!initiated) {
//                    init();
//                }
//
//                // draw red background
//                background.setBounds(itemView.getRight() - 100 + (int) dX, itemView.getTop(), itemView.getRight(), itemView.getBottom());
//                background.draw(c);
//
//                // draw x mark
//                int itemHeight = itemView.getBottom() - itemView.getTop();
//                int intrinsicWidth = xMark.getIntrinsicWidth();
//                int intrinsicHeight = xMark.getIntrinsicWidth();
//
//                int xMarkLeft = itemView.getRight() - xMarkMargin - intrinsicWidth;
//                int xMarkRight = itemView.getRight() - xMarkMargin;
//                int xMarkTop = itemView.getTop() + (itemHeight - intrinsicHeight)/2;
//                int xMarkBottom = xMarkTop + intrinsicHeight;
//                xMark.setBounds(xMarkLeft, xMarkTop, xMarkRight, xMarkBottom);

//                xMark.draw(c);
                Float newDx = dX;
                if (newDx <= -250f) {
                    newDx = -250f;
                }

//                Collections.sort(list, new Comparator<AppDataUsageModel>() {
//                    @Override
//                    public int compare(AppDataUsageModel o1, AppDataUsageModel o2) {
//                        return o1.getUid();
//                    }
//                });


//                xMark = ContextCompat.getDrawable(getContext(), R.drawable.ic_baseline_close_24);
//                xMark.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_ATOP);
//                xMarkMargin = (int) getContext().getResources().getDimension(R.dimen.margin_small);
//
//                float translationX = dX;
////                View itemView = viewHolder.itemView;
//                float height = (float)itemView.getBottom() - (float)itemView.getTop();
//
//                if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE && dX <= 0) // Swiping Left
//                {
//                    translationX = -Math.min(-dX, height * 2);
//
//                    paint.setColor(Color.RED);
//                    RectF background = new RectF((float)itemView.getRight() + dX - 100 ,(float)itemView.getTop(), (float)itemView.getRight(), (float)itemView.getBottom());
//                    c.drawRoundRect(background, 45, 45,  paint);
//
//                    int itemHeight = itemView.getBottom() - itemView.getTop();
//                    int intrinsicWidth = xMark.getIntrinsicWidth();
//                    int intrinsicHeight = xMark.getIntrinsicHeight();
//
//                    int xMarkLeft = itemView.getRight() - xMarkMargin - intrinsicWidth;
//                    int xMarkRight = itemView.getRight() - xMarkMargin;
//                    int xMarkTop = itemView.getTop() + (itemHeight - intrinsicHeight)/2;
//                    int xMarkBottom = xMarkTop + intrinsicHeight;
//                    xMark.setBounds(xMarkLeft, xMarkTop, xMarkRight, xMarkBottom);
//                    xMark.draw(c);


//                    viewHolder.itemView.setTranslationX(translationX);
//                }
//                else if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE && dX > 0) // Swiping Right
//                {
//                    translationX = Math.min(dX, height * 2);
//                    paint.setColor(Color.RED);
//                    RectF background = new RectF((float)itemView.getRight() + 100, (float)itemView.getTop(), (float)itemView.getRight(), (float)itemView.getBottom());
//                    c.drawRect(background, paint);
//                }

                super.onChildDraw(c, recyclerView, viewHolder, dX , dY, actionState, isCurrentlyActive);
            }


        };

        itemTouchHelper = new ItemTouchHelper(simpleCallback);
        itemTouchHelper.attachToRecyclerView(mListView);

        mAddAppClickListener = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OneUiSheet dialog = new OneUiSheet(getContext());
                View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.layout_app_data_limit_add, null);

                LinearLayout appPicker = dialogView.findViewById(R.id.app_picker);
                CardView appIconView = dialogView.findViewById(R.id.app_icon_view);
                ImageView appIcon = appPicker.findViewById(R.id.app_icon);
                TextView appName = appPicker.findViewById(R.id.app_name);
                EditText dataLimitInput = dialogView.findViewById(R.id.data_limit);
                TabLayout dataTypeSwitcher = dialogView.findViewById(R.id.data_type_switcher);
                ConstraintLayout footer = dialogView.findViewById(R.id.footer);
                TextView cancel = footer.findViewById(R.id.cancel);
                TextView ok = footer.findViewById(R.id.ok);
                mDataType = dialogView.findViewById(R.id.data_type_switcher);
                mDataTypeMB = dialogView.findViewById(R.id.data_type_mb);
                mDataTypeGB = dialogView.findViewById(R.id.data_type_gb);

                appPicker.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        OneUiSheet dialog = new OneUiSheet(getContext());
                        View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.layout_apps, null);

                        mProgress = dialogView.findViewById(R.id.apps_progress);
                        mAppsView = dialogView.findViewById(R.id.apps_view);
                        EditText search = dialogView.findViewById(R.id.search_app);
                        TabLayout appTypeSwitcher = dialogView.findViewById(R.id.app_type_switcher);

                        if (mAppsList.size() < 1 && mSystemAppsList.size() < 1) {
                            AppDataUsageModel model = null;
                            for (int i = 0; i < list.size(); i++) {
                                model = list.get(i);
                                model.setIsAppsList(true);
                                if (!model.isSystemApp()) {
                                    mAppsList.add(model);
                                } else {
                                    mSystemAppsList.add(model);
                                }
                            }
                        }

                        Collections.sort(mAppsList, new Comparator<AppDataUsageModel>() {
                            @Override
                            public int compare(AppDataUsageModel o1, AppDataUsageModel o2) {
                                return o1.getAppName().compareTo(o2.getAppName());
                            }
                        });

                        Collections.sort(mSystemAppsList, new Comparator<AppDataUsageModel>() {
                            @Override
                            public int compare(AppDataUsageModel o1, AppDataUsageModel o2) {
                                return o1.getAppName().compareTo(o2.getAppName());
                            }
                        });

                        adapter = new AppDataLimitAdapter(mAppsList, getContext());
                        adapter.setDialog(dialog);
                        mAppsView.setAdapter(adapter);
                        mAppsView.setLayoutManager(new LinearLayoutManager(getContext()));

                        appTypeSwitcher.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
                            @Override
                            public void onTabSelected(TabLayout.Tab tab) {
                                search.setText("");
                                search.clearFocus();
                                if (list.size() > 1) {
                                    if (tab.getPosition() == 0) {
                                        adapter = new AppDataLimitAdapter(mAppsList, getContext());
                                    } else {
                                        adapter = new AppDataLimitAdapter(mSystemAppsList, getContext());
                                    }
                                }
                                mAppsView.setAdapter(adapter);
                                mAppsView.setLayoutManager(new LinearLayoutManager(getContext()));
                            }

                            @Override
                            public void onTabUnselected(TabLayout.Tab tab) {

                            }

                            @Override
                            public void onTabReselected(TabLayout.Tab tab) {

                            }
                        });

                        search.addTextChangedListener(new TextWatcher() {
                            @Override
                            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

                            }

                            @Override
                            public void onTextChanged(CharSequence s, int start, int before, int count) {
                                List<AppDataUsageModel> searchList = new ArrayList<>();
                                if (s.length() > 0) {
                                    for (int i = 0; i < list.size(); i++) {
                                        AppDataUsageModel model = list.get(i);
                                        if (model.getAppName().toLowerCase().contains(s.toString().toLowerCase())) {
                                            model.setIsAppsList(true);
                                            searchList.add(model);
                                        }
                                    }
                                    searchAdapter = new AppDataLimitAdapter(searchList, getContext());
                                    searchAdapter.setDialog(dialog);
                                    mAppsView.setAdapter(searchAdapter);
                                } else {
                                    mAppsView.setAdapter(adapter);
                                }
                                mAppsView.setLayoutManager(new LinearLayoutManager(getContext()));
                            }

                            @Override
                            public void afterTextChanged(Editable s) {

                            }
                        });

                        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                            @Override
                            public void onDismiss(DialogInterface dialog) {
                                AppDataUsageModel selectedModel;
                                if (searchAdapter != null) {
                                    selectedModel = searchAdapter.getSelectedAppModel();
                                }
                                else {
                                    selectedModel = adapter.getSelectedAppModel();
                                }
                                if (selectedModel != null) {
                                    try {
                                        appIcon.setImageDrawable(getContext().getPackageManager().getApplicationIcon(selectedModel.getPackageName()));
                                    } catch (PackageManager.NameNotFoundException e) {
                                        e.printStackTrace();
                                    }
                                    appIconView.setVisibility(View.VISIBLE);
                                    appName.setText(selectedModel.getAppName());
                                    if (SharedPreferences.getAppDataLimitPrefs(getContext()).getString(selectedModel.getPackageName(), null) != null) {

                                    }
                                }
                                else {

                                }
                            }
                        });

                        dialog.setContentView(dialogView);
                        dialog.setCanceledOnTouchOutside(false);
                        dialog.show();
                    }
                });

                cancel.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        dialog.dismiss();
                    }
                });

                ok.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AppDataUsageModel selectedModel = adapter.getSelectedAppModel();
                        if (selectedModel == null) {
                            selectedModel = searchAdapter.getSelectedAppModel();
                        }
                        if (selectedModel == null) {
                            // Neither list has a selection yet: nothing to add, and the code below
                            // reads the package name off it.
                            return;
                        }
                        InputMethodManager manager = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                        if (SharedPreferences.getAppDataLimitPrefs(getContext()).getString(selectedModel.getPackageName(), null) != null) {
//                            dialog.dismiss();
                            SemToast.makeText(getContext(), "App is already added", Toast.LENGTH_LONG).show();
                            manager.hideSoftInputFromWindow(dialog.getWindow().getDecorView().getWindowToken(), 0);
                        }
                        else {
                            if (selectedModel != null) {
                                if (dataLimitInput.getText().toString().length() <= 0) {
                                    dataLimitInput.setBackground(getResources().getDrawable(R.drawable.text_input_error_background, null));
                                    dataLimitInput.requestFocus();
                                    manager.toggleSoftInput(InputMethodManager.SHOW_IMPLICIT, 0);
                                }
                                else {
                                    Log.e(TAG, "onClick: " );
                                    Float dataLimit = Float.parseFloat(dataLimitInput.getText().toString());
                                    int dataType;
                                    if (dataTypeSwitcher.getTabAt(0).isSelected()) {
                                        if (dataLimit >= 1024) {
                                            dataType = 1;
                                            dataLimit = dataLimit / 1024;
                                        } else {
                                            dataLimit = dataLimit;
                                            dataType = dataTypeSwitcher.getSelectedTabPosition();
                                        }
                                    } else {
                                        dataLimit = dataLimit * 1024f;
                                        dataType = dataTypeSwitcher.getSelectedTabPosition();
                                    }

                                    String[] data = new String[] {dataLimit.toString(), dataLimitInput.getText().toString(), String.valueOf(dataType)};

                                    Gson gson = new Gson();

                                    String jsonText = gson.toJson(data);

                                    SharedPreferences.getAppDataLimitPrefs(getContext()).edit()
                                            .putString(selectedModel.getPackageName(), jsonText).apply();


                                    dialog.dismiss();

                                    selectedModel.setDataLimit(data[1]);
                                    selectedModel.setDataType(data[2]);
                                    selectedModel.setIsAppsList(false);
                                    mList.add(selectedModel);
                                    Collections.sort(mList, new Comparator<AppDataUsageModel>() {
                                        @Override
                                        public int compare(AppDataUsageModel o1, AppDataUsageModel o2) {
                                            return o1.getAppName().compareTo(o2.getAppName());
                                        }
                                    });
                                    mAdapter.notifyItemInserted(mList.indexOf(selectedModel));
                                    mEmptyList.setVisibility(View.GONE);
//                                    Set<AppDataUsageModel> set = new HashSet<>();
//                                    set.addAll(mList);
                                    String monitorAppsList = gson.toJson(mList, type);
                                    SharedPreferences.getAppDataLimitPrefs(getContext()).edit()
                                            .putString("monitor_apps_list", monitorAppsList).apply();
                                    startMonitorIfNeeded();
                                }

//                                handler.createAppDataMonitorList(mAdapter.getSelectedAppModel());

                            }
                        }

                    }
                });

                dialog.setContentView(dialogView);
                dialog.show();
            }
        };

        return view;
    }

    @Override
    public void onPause() {
        super.onPause();
        if (loadAppsData != null) {
            loadAppsData.cancel();
        }
        for (int i = 0; i < toRemoveList.size(); i++) {
            Log.e(TAG, "onPause: " + toRemoveList.get(i).getAppName());
            SharedPreferences.getAppDataLimitPrefs(getActivity()).edit().remove(toRemoveList.get(i).getPackageName()).apply();
        }
        toRemoveList.clear();
    }

    @Override
    public void onDestroyView() {
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroyView();
    }

    public class GetInstalledApplications {
        public void execute() {
            Context ctx = getContext();
            if (ctx == null) {
                return;
            }
            final Context appContext = ctx.getApplicationContext();
            com.drnoob.datamonitor.utils.AppExecutors.io().execute(() -> {
                PackageManager manager = appContext.getPackageManager();
                List<ApplicationInfo> apps = manager.getInstalledApplications(0);
                List<AppDataUsageModel> userApps = new ArrayList<>();
                List<AppDataUsageModel> systemApps = new ArrayList<>();
                for (ApplicationInfo info : apps) {
                    if ((info.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                        systemApps.add(new AppDataUsageModel(manager.getApplicationLabel(info).toString(),
                                info.packageName, info.uid, true, true));
                    } else {
                        userApps.add(new AppDataUsageModel(manager.getApplicationLabel(info).toString(),
                                info.packageName, info.uid, true, true));
                    }
                }
                Collections.sort(userApps, (o1, o2) -> o1.getAppName().compareTo(o2.getAppName()));
                Collections.sort(systemApps, (o1, o2) -> o1.getAppName().compareTo(o2.getAppName()));
                com.drnoob.datamonitor.utils.AppExecutors.postMain(() -> {
                    mAppsList.clear();
                    mAppsList.addAll(userApps);
                    mSystemAppsList.clear();
                    mSystemAppsList.addAll(systemApps);
                });
            });
        }
    }

    private class LoadAppsData {
        private java.util.concurrent.Future<?> future;

        public void execute() {
            Context ctx = getContext();
            if (ctx == null) {
                return;
            }
            final Context appContext = ctx.getApplicationContext();
            final List<AppDataUsageModel> snapshot = new ArrayList<>(list);
            future = com.drnoob.datamonitor.utils.AppExecutors.io().submit(() -> {
                List<AppDataUsageModel> loaded = new ArrayList<>();
                Gson gson = new Gson();
                android.content.SharedPreferences prefs = SharedPreferences.getAppDataLimitPrefs(appContext);
                for (int i = 0; i < snapshot.size(); i++) {
                    if (Thread.currentThread().isInterrupted()) {
                        return;
                    }
                    AppDataUsageModel model = snapshot.get(i);
                    String jsonText = prefs.getString(model.getPackageName(), null);
                    if (jsonText != null) {
                        String[] data = gson.fromJson(jsonText, String[].class);
                        if (data != null && data.length >= 3) {
                            model.setDataLimit(data[1]);
                            model.setDataType(data[2]);
                            model.setIsAppsList(false);
                            loaded.add(model);
                        }
                    }
                }
                Collections.sort(loaded, (o1, o2) -> o1.getAppName().compareTo(o2.getAppName()));
                com.drnoob.datamonitor.utils.AppExecutors.postMain(() -> {
                    if (!isAdded()) {
                        return;
                    }
                    mList.clear();
                    mList.addAll(loaded);
                    if (mAdapter != null) {
                        mAdapter.notifyDataSetChanged();
                    }
                    if (mProgress != null) {
                        mProgress.setVisibility(View.GONE);
                    }
                    if (mEmptyList != null) {
                        mEmptyList.setVisibility(mList.isEmpty() ? View.VISIBLE : View.GONE);
                    }
                });
            });
        }

        public void cancel() {
            if (future != null) {
                future.cancel(true);
            }
        }
    }

    /**
     * The monitor runs exactly when at least one app has a saved limit. The static mList is filled
     * asynchronously by LoadAppsData, so it cannot answer that question; the saved list can, and
     * both the screen opening and a saved limit ask it here.
     */
    private void startMonitorIfNeeded() {
        if (getContext() == null) {
            return;
        }
        String saved = SharedPreferences.getAppDataLimitPrefs(getContext()).getString("monitor_apps_list", null);
        List<AppDataUsageModel> savedLimits = new Gson().fromJson(saved, type);
        if (savedLimits != null && !savedLimits.isEmpty()) {
            getContext().startService(new Intent(getContext(), AppDataUsageMonitor.class));
            Log.d(TAG, "startMonitorIfNeeded: started app-limit monitor");
        } else {
            AppDataUsageMonitor.stopMonitor(getContext());
            getContext().stopService(new Intent(getContext(), AppDataUsageMonitor.class));
        }
    }

    /** The hairline One UI draws between rows inside one card, and not after the last one. */
    private static androidx.recyclerview.widget.DividerItemDecoration oneUiDivider(android.content.Context context) {
        androidx.recyclerview.widget.DividerItemDecoration divider =
                new androidx.recyclerview.widget.DividerItemDecoration(
                        context, androidx.recyclerview.widget.DividerItemDecoration.VERTICAL);
        android.graphics.drawable.Drawable line =
                androidx.core.content.ContextCompat.getDrawable(context, R.drawable.oneui_list_divider);
        if (line != null) {
            divider.setDrawable(line);
        }
        return divider;
    }

}
