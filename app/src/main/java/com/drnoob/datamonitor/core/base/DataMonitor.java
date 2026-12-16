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

package com.drnoob.datamonitor.core.base;

import android.app.Application;

public class DataMonitor extends Application {
    // Deliberately not applying Material You dynamic colour: every interactive colour in this app
    // is meant to come from the One UI design library, and dynamic colour rewrote colorPrimary at
    // runtime with a wallpaper tone, so the SESL switch track and the segmented pill rendered
    // #445E91 in light and #ADC6FF in dark instead of the library's blue.
    @Override
    public void onCreate() {
        super.onCreate();
    }
}
