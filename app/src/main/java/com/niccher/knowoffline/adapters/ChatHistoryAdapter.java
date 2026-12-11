package com.niccher.knowoffline.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.niccher.knowoffline.R;
import com.niccher.knowoffline.db.ChatSession;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ChatHistoryAdapter extends RecyclerView.Adapter<ChatHistoryAdapter.ViewHolder> {

    public interface OnSessionClickListener {
        void onSessionClick(ChatSession session);
        void onDeleteClick(ChatSession session);
        void onSessionLongClick(ChatSession session);
    }

    private final List<ChatSession> sessions;
    private final OnSessionClickListener listener;
    private static final SimpleDateFormat sdf =
            new SimpleDateFormat("MMM d, yyyy  h:mm a", Locale.getDefault());

    public ChatHistoryAdapter(List<ChatSession> sessions, OnSessionClickListener listener) {
        this.sessions = sessions;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_chat_history_row, parent, false);
        return new ViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ChatSession session = sessions.get(position);
        holder.txtTitle.setText(session.title);
        holder.txtPin.setVisibility(session.isPinned ? View.VISIBLE : View.GONE);
        holder.txtTime.setText(sdf.format(new Date(session.createdAt)));
        holder.txtModel.setText(session.modelUsed != null ? session.modelUsed : "Unknown");
        
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onSessionClick(session);
        });

        holder.itemView.setOnLongClickListener(v -> {
            if (listener != null) listener.onSessionLongClick(session);
            return true;
        });

        holder.btnDelete.setOnClickListener(v -> {
            if (listener != null) listener.onDeleteClick(session);
        });
    }

    @Override
    public int getItemCount() {
        return sessions.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView txtTitle, txtPin, txtTime, txtModel;
        ImageButton btnDelete;

        ViewHolder(View v) {
            super(v);
            txtTitle = v.findViewById(R.id.txt_history_title);
            txtPin   = v.findViewById(R.id.txt_history_pin);
            txtTime  = v.findViewById(R.id.txt_history_time);
            txtModel = v.findViewById(R.id.txt_history_model);
            btnDelete = v.findViewById(R.id.btn_delete_chat);
        }
    }
}
