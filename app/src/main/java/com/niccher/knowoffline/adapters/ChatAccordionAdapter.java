package com.niccher.knowoffline.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.niccher.knowoffline.R;
import com.niccher.knowoffline.db.ChatSession;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ChatAccordionAdapter extends RecyclerView.Adapter<ChatAccordionAdapter.ViewHolder> {

    private List<ChatSession> sessions;
    private OnSessionClickListener listener;
    private int expandedPosition = -1;

    public interface OnSessionClickListener {
        void onSessionClick(ChatSession session);
    }

    public ChatAccordionAdapter(List<ChatSession> sessions, OnSessionClickListener listener) {
        this.sessions = sessions;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_chat_accordion, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ChatSession session = sessions.get(position);
        
        holder.txtTitle.setText(session.title);
        
        SimpleDateFormat sdf = new SimpleDateFormat("MMM d, yyyy h:mm a", Locale.getDefault());
        holder.txtDate.setText("First Sent: " + sdf.format(new Date(session.createdAt)));
        
        String model = session.modelUsed != null ? session.modelUsed : "Unknown Model";
        holder.txtModel.setText("Model: " + model);

        final boolean isExpanded = position == expandedPosition;
        holder.layoutBody.setVisibility(isExpanded ? View.VISIBLE : View.GONE);
        holder.layoutHeader.setActivated(isExpanded);

        holder.layoutHeader.setOnClickListener(v -> {
            int previousExpandedPosition = expandedPosition;
            expandedPosition = isExpanded ? -1 : position;
            notifyItemChanged(previousExpandedPosition);
            notifyItemChanged(position);
        });

        holder.btnLoad.setOnClickListener(v -> {
            if (listener != null) {
                listener.onSessionClick(session);
            }
        });
    }

    @Override
    public int getItemCount() {
        return sessions.size();
    }

    public void updateData(List<ChatSession> newSessions) {
        this.sessions = newSessions;
        this.expandedPosition = -1;
        notifyDataSetChanged();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        LinearLayout layoutHeader, layoutBody;
        TextView txtTitle, txtDate, txtModel;
        Button btnLoad;

        ViewHolder(View itemView) {
            super(itemView);
            layoutHeader = itemView.findViewById(R.id.layout_header);
            layoutBody = itemView.findViewById(R.id.layout_body);
            txtTitle = itemView.findViewById(R.id.txt_chat_title);
            txtDate = itemView.findViewById(R.id.txt_chat_date);
            txtModel = itemView.findViewById(R.id.txt_chat_model);
            btnLoad = itemView.findViewById(R.id.btn_load_chat);
        }
    }
}
