package com.niccher.knowoffline;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.niccher.knowoffline.adapters.ChatHistoryAdapter;
import com.niccher.knowoffline.db.AppDatabase;
import com.niccher.knowoffline.db.ChatSession;

import java.util.List;

public class ChatHistoryBottomSheet extends BottomSheetDialogFragment {

    public interface OnSessionSelectedListener {
        void onSessionSelected(ChatSession session);
    }

    private OnSessionSelectedListener listener;

    public void setOnSessionSelectedListener(OnSessionSelectedListener listener) {
        this.listener = listener;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_chat_history_modal, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        RecyclerView recycler = view.findViewById(R.id.recycler_history_modal);
        TextView txtEmpty = view.findViewById(R.id.txt_empty_history);
        recycler.setLayoutManager(new LinearLayoutManager(getContext()));

        new Thread(() -> {
            AppDatabase db = AppDatabase.getDatabase(requireContext());
            List<ChatSession> sessions = db.chatDao().getAllSessions();
            requireActivity().runOnUiThread(() -> {
                if (sessions.isEmpty()) {
                    recycler.setVisibility(View.GONE);
                    txtEmpty.setVisibility(View.VISIBLE);
                } else {
                    recycler.setVisibility(View.VISIBLE);
                    txtEmpty.setVisibility(View.GONE);
                    ChatHistoryAdapter adapter = new ChatHistoryAdapter(sessions, session -> {
                        if (listener != null) listener.onSessionSelected(session);
                        dismiss();
                    });
                    recycler.setAdapter(adapter);
                }
            });
        }).start();
    }
}
