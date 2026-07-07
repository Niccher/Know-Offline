package com.niccher.knowoffline.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.niccher.knowoffline.ChatMessage;
import com.niccher.knowoffline.R;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ChatAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private final List<ChatMessage> messageList;
    private final SimpleDateFormat timeFormatter;

    public ChatAdapter(List<ChatMessage> messageList) {
        this.messageList = messageList;
        // Initializes a detailed timestamp format (e.g., "Tue, Jul 7, 2026 8:15:30 PM")
        this.timeFormatter = new SimpleDateFormat("EEE, MMM d, yyyy h:mm:ss a", Locale.getDefault());
    }

    @Override
    public int getItemViewType(int position) {
        return messageList.get(position).getType();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == ChatMessage.TYPE_USER) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_chat_bubble_user, parent, false);
            return new UserViewHolder(view);
        } else {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_chat_bubble_ai, parent, false);
            return new AiViewHolder(view);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        ChatMessage message = messageList.get(position);

        // Fallback: If your model has a timestamp long, convert it. If not, use current time.
        String timeString;
        try {
            timeString = timeFormatter.format(new Date(message.getTimestamp()));
        } catch (Exception e) {
            timeString = timeFormatter.format(new Date());
        }

        if (holder instanceof UserViewHolder) {
            UserViewHolder userHolder = (UserViewHolder) holder;
            userHolder.txtUserMessage.setText(message.getMessage());
            userHolder.txtUserTime.setText(timeString);

        } else if (holder instanceof AiViewHolder) {
            AiViewHolder aiHolder = (AiViewHolder) holder;
            aiHolder.txtAiMessage.setText(message.getMessage());
            aiHolder.txtAiTime.setText(timeString);
        }
    }

    @Override
    public int getItemCount() {
        return messageList.size();
    }

    // --- VIEW HOLDERS ---

    static class UserViewHolder extends RecyclerView.ViewHolder {
        TextView txtUserMessage;
        TextView txtUserTime;

        UserViewHolder(View itemView) {
            super(itemView);
            txtUserMessage = itemView.findViewById(R.id.txt_user_message);
            txtUserTime = itemView.findViewById(R.id.txt_user_time);
        }
    }

    static class AiViewHolder extends RecyclerView.ViewHolder {
        TextView txtAiMessage;
        TextView txtAiTime;

        AiViewHolder(View itemView) {
            super(itemView);
            // Corrected to reference the modern layout resource structures cleanly
            txtAiMessage = itemView.findViewById(R.id.txt_system_message);
            txtAiTime = itemView.findViewById(R.id.txt_system_time);
        }
    }
}