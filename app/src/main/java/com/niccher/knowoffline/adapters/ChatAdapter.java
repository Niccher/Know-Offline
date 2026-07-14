package com.niccher.knowoffline.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.net.Uri;
import java.io.File;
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
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_chat_bubble_user, parent, false);
            return new UserViewHolder(view);
        } else {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_chat_bubble_ai, parent, false);
            return new AiViewHolder(view);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        ChatMessage message = messageList.get(position);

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

            if (message.getImagePath() != null) {
                userHolder.imgUserAttachment.setVisibility(View.VISIBLE);
                userHolder.imgUserAttachment.setImageURI(Uri.fromFile(new File(message.getImagePath())));
            } else {
                userHolder.imgUserAttachment.setVisibility(View.GONE);
            }

        } else if (holder instanceof AiViewHolder) {
            AiViewHolder aiHolder = (AiViewHolder) holder;
            aiHolder.txtAiMessage.setText(message.getMessage());
            aiHolder.txtAiTime.setText(timeString);

            // Show generation metadata (elapsed time, token rate) only on completed AI responses
            String meta = message.getMetadata();
            if (meta != null && !meta.isEmpty()) {
                aiHolder.txtAiMeta.setText(meta);
                aiHolder.txtAiMeta.setVisibility(View.VISIBLE);
            } else {
                aiHolder.txtAiMeta.setVisibility(View.GONE);
            }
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
        ImageView imgUserAttachment;

        UserViewHolder(View itemView) {
            super(itemView);
            txtUserMessage    = itemView.findViewById(R.id.txt_user_message);
            txtUserTime       = itemView.findViewById(R.id.txt_user_time);
            imgUserAttachment = itemView.findViewById(R.id.img_user_attachment);
        }
    }

    static class AiViewHolder extends RecyclerView.ViewHolder {
        TextView txtAiMessage;
        TextView txtAiTime;
        TextView txtAiMeta;

        AiViewHolder(View itemView) {
            super(itemView);
            txtAiMessage = itemView.findViewById(R.id.txt_system_message);
            txtAiTime    = itemView.findViewById(R.id.txt_system_time);
            txtAiMeta    = itemView.findViewById(R.id.txt_ai_meta);
        }
    }
}