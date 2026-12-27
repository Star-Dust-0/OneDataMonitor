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

package com.drnoob.datamonitor.core.task;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.Log;

import androidx.annotation.NonNull;

import com.drnoob.datamonitor.adapters.data.AppDataUsageModel;

import java.util.ArrayList;
import java.util.List;

public class DatabaseHandler extends SQLiteOpenHelper {
    private static final String TAG = DatabaseHandler.class.getSimpleName();
    private static final String DATABASE_NAME = "appDataUsage";
    private static final int DATABASE_VERSION = 12;

    private static volatile DatabaseHandler sInstance;

    public static DatabaseHandler getInstance(@NonNull Context context) {
        if (sInstance == null) {
            synchronized (DatabaseHandler.class) {
                if (sInstance == null) {
                    sInstance = new DatabaseHandler(context.getApplicationContext());
                }
            }
        }
        return sInstance;
    }

    private DatabaseHandler(@NonNull Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        Log.e(TAG, "onCreate: ");
        String createTable = "CREATE TABLE app_data_usage(uid INTEGER PRIMARY KEY, app_name TEXT," +
                "package_name TEXT, system_app BOOLEAN)";
        db.execSQL(createTable);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS app_data_usage");
        onCreate(db);
    }

    public void addData(AppDataUsageModel model) {
        ContentValues values = new ContentValues();
        values.put("uid", model.getUid());
        values.put("app_name", model.getAppName());
        values.put("package_name", model.getPackageName());
        values.put("system_app", model.isSystemApp());

        try {
            SQLiteDatabase database = this.getWritableDatabase();
            database.insert("app_data_usage", null, values);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public boolean hasUsageData() {
        try {
            SQLiteDatabase database = this.getReadableDatabase();
            try (Cursor cursor = database.rawQuery("SELECT 1 FROM app_data_usage LIMIT 1", null)) {
                return cursor.moveToFirst();
            }
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public List<AppDataUsageModel> getUsageList() {
        List<AppDataUsageModel> mList = new ArrayList<>();
        String selectQuery = "SELECT * FROM app_data_usage";

        try {
            SQLiteDatabase database = this.getReadableDatabase();
            try (Cursor cursor = database.rawQuery(selectQuery, null)) {
                int uidIdx = cursor.getColumnIndex("uid");
                int appNameIdx = cursor.getColumnIndex("app_name");
                int pkgIdx = cursor.getColumnIndex("package_name");
                int sysIdx = cursor.getColumnIndex("system_app");
                while (cursor.moveToNext()) {
                    AppDataUsageModel model = new AppDataUsageModel();
                    if (uidIdx >= 0) model.setUid(cursor.getInt(uidIdx));
                    if (appNameIdx >= 0) model.setAppName(cursor.getString(appNameIdx));
                    if (pkgIdx >= 0) model.setPackageName(cursor.getString(pkgIdx));
                    if (sysIdx >= 0) model.setIsSystemApp(cursor.getInt(sysIdx) != 0);
                    mList.add(model);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        return mList;
    }

    public int updateData(AppDataUsageModel model) {
        ContentValues values = new ContentValues();
        try {
            SQLiteDatabase database = this.getWritableDatabase();
            return database.update("app_data_usage", values, "uid =?",
                    new String[]{String.valueOf(model.getUid())});
        } catch (Exception e) {
            e.printStackTrace();
            return 0;
        }
    }

    public void createAppDataMonitorList(AppDataUsageModel model) {
        ContentValues values = new ContentValues();
        values.put("uid", model.getUid());
        values.put("app_name", model.getAppName());
        values.put("package_name", model.getPackageName());
        values.put("system_app", model.isSystemApp());

        try {
            SQLiteDatabase database = this.getWritableDatabase();
            database.insert("app_data_monitor_list", null, values);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public List<AppDataUsageModel> getAppMonitorList() {
        List<AppDataUsageModel> mList = new ArrayList<>();
        String selectQuery = "SELECT * FROM app_data_monitor_list";

        try {
            SQLiteDatabase database = this.getReadableDatabase();
            try (Cursor cursor = database.rawQuery(selectQuery, null)) {
                int uidIdx = cursor.getColumnIndex("uid");
                int appNameIdx = cursor.getColumnIndex("app_name");
                int pkgIdx = cursor.getColumnIndex("package_name");
                int sysIdx = cursor.getColumnIndex("system_app");
                while (cursor.moveToNext()) {
                    AppDataUsageModel model = new AppDataUsageModel();
                    if (uidIdx >= 0) model.setUid(cursor.getInt(uidIdx));
                    if (appNameIdx >= 0) model.setAppName(cursor.getString(appNameIdx));
                    if (pkgIdx >= 0) model.setPackageName(cursor.getString(pkgIdx));
                    if (sysIdx >= 0) model.setIsSystemApp(cursor.getInt(sysIdx) != 0);
                    mList.add(model);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        return mList;
    }
}
