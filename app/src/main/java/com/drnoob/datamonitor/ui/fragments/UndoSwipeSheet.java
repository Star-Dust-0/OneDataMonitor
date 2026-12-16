/*
 * Copyright (C) 2021 Dr.NooB
 *
 * This file is a part of Data Monitor <https://github.com/itsdrnoob/DataMonitor>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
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

import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.drnoob.datamonitor.R;

import dev.oneuiproject.oneui.app.SemBottomSheetDialogFragment;

/**
 * The small One UI sheet that replaces the undo snackbar: one message line and one Undo button.
 * Dismissing the sheet any other way counts as "not undone", so the caller commits the removal.
 */
public class UndoSwipeSheet extends SemBottomSheetDialogFragment {

    public interface Listener {
        void onUndo();

        void onDismissed();
    }

    private String message;
    private Listener listener;
    private boolean undone = false;

    public UndoSwipeSheet() {
        super(R.layout.sheet_undo);
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        TextView messageView = view.findViewById(R.id.undo_message);
        if (messageView != null) {
            messageView.setText(message);
        }
        View undoAction = view.findViewById(R.id.undo_action);
        if (undoAction != null) {
            undoAction.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    undone = true;
                    if (listener != null) {
                        listener.onUndo();
                    }
                    dismissAllowingStateLoss();
                }
            });
        }
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        super.onDismiss(dialog);
        if (!undone && listener != null) {
            listener.onDismissed();
        }
    }
}
