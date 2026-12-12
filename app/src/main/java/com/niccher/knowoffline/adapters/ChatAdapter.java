package com.niccher.knowoffline.adapters;

import android.content.Context;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.niccher.knowoffline.ChatMessage;
import com.niccher.knowoffline.R;
import com.niccher.knowoffline.ReasoningParser;
import com.niccher.knowoffline.ThemeHelper;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class ChatAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface ChatClickListener {
        void onSpeakClicked(String text);
        void onImageClicked(String imagePath);
        void onRegenerateClicked(int position);
        void onEditMessageClicked(int position);
    }

    private final List<ChatMessage> messageList;
    private final SimpleDateFormat timeFormatter;
    private final ChatClickListener clickListener;
    private final Set<Integer> expandedThinkIds = new HashSet<>();

    public ChatAdapter(List<ChatMessage> messageList, ChatClickListener clickListener) {
        this.messageList = messageList;
        this.clickListener = clickListener;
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

            if (userHolder.btnEditMessage != null) {
                userHolder.btnEditMessage.setOnClickListener(v -> {
                    int pos = holder.getAdapterPosition();
                    if (clickListener != null && pos != RecyclerView.NO_POSITION) {
                        clickListener.onEditMessageClicked(pos);
                    }
                });
            }

            File imgFile = (message.getImagePath() != null && !message.getImagePath().isEmpty())
                    ? new File(message.getImagePath()) : null;
            if (imgFile != null && imgFile.exists() && imgFile.isFile()) {
                userHolder.imgUserAttachment.setVisibility(View.VISIBLE);
                userHolder.imgUserAttachment.setImageURI(Uri.fromFile(imgFile));

                // Clicking on user attachment opens modal
                userHolder.imgUserAttachment.setOnClickListener(v -> {
                    if (clickListener != null) {
                        clickListener.onImageClicked(message.getImagePath());
                    }
                });
            } else {
                userHolder.imgUserAttachment.setImageDrawable(null);
                userHolder.imgUserAttachment.setOnClickListener(null);
                userHolder.imgUserAttachment.setVisibility(View.GONE);
            }

        } else if (holder instanceof AiViewHolder) {
            AiViewHolder aiHolder = (AiViewHolder) holder;
            aiHolder.txtAiTime.setText(timeString);

            // Show generation metadata
            Context context = holder.itemView.getContext();
            boolean hideMetrics = context.getSharedPreferences("KnowOfflinePrefs", Context.MODE_PRIVATE).getBoolean("hideMetrics", false);
            String meta = message.getMetadata();
            if (!hideMetrics && meta != null && !meta.isEmpty()) {
                aiHolder.txtAiMeta.setText(meta);
                aiHolder.txtAiMeta.setVisibility(View.VISIBLE);
            } else {
                aiHolder.txtAiMeta.setVisibility(View.GONE);
            }

            // Bind copy full answer click (strips internal <think> reasoning tags)
            if (aiHolder.btnCopyMessage != null) {
                aiHolder.btnCopyMessage.setOnClickListener(v -> {
                    String copyText = ReasoningParser.stripThinking(message.getMessage());
                    android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                            context.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        android.content.ClipData clip = android.content.ClipData.newPlainText("AI Response", copyText);
                        clipboard.setPrimaryClip(clip);
                        Toast.makeText(context, "Response copied to clipboard", Toast.LENGTH_SHORT).show();
                    }
                });
            }

            // Bind speech click (speaks clean answer without <think> reasoning or backticks)
            aiHolder.btnTts.setOnClickListener(v -> {
                if (clickListener != null) {
                    String speakText = ReasoningParser.stripThinking(message.getMessage()).replaceAll("`", "");
                    clickListener.onSpeakClicked(speakText);
                }
            });

            // Bind regenerate click
            aiHolder.btnRegenerate.setOnClickListener(v -> {
                int pos = holder.getAdapterPosition();
                if (clickListener != null && pos != RecyclerView.NO_POSITION) {
                    clickListener.onRegenerateClicked(pos);
                }
            });

            // Dynamically render collapsible <think> reasoning block + Markdown & Code splits
            aiHolder.layoutMessageBody.removeAllViews();
            ReasoningParser.ParsedResponse parsed = ReasoningParser.parse(message.getMessage());
            if (parsed.hasThinking()) {
                addThinkingBlockToLayout(context, aiHolder.layoutMessageBody, message, parsed);
            }
            if (!parsed.answerText.isEmpty()) {
                renderMarkdown(context, aiHolder.layoutMessageBody, parsed.answerText);
            } else if (!parsed.hasThinking()) {
                renderMarkdown(context, aiHolder.layoutMessageBody, message.getMessage());
            }
        }
    }

    private void addThinkingBlockToLayout(Context context, LinearLayout container,
                                          ChatMessage message, ReasoningParser.ParsedResponse parsed) {
        final int msgKey = System.identityHashCode(message);
        final boolean isExpanded = parsed.isThinkingInProgress || expandedThinkIds.contains(msgKey);

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.setMargins(0, 0, 0, 10);
        card.setLayoutParams(cardParams);
        card.setBackgroundColor(ThemeHelper.resolveColorAttr(context, R.attr.appColorSurface));
        card.setPadding(16, 12, 16, 12);

        TextView txtHeader = new TextView(context);
        String label = parsed.isThinkingInProgress
                ? "💭 Thinking… ▾"
                : (isExpanded ? "💭 Thinking Process ▾" : "💭 Thinking Process ▸");
        txtHeader.setText(label);
        txtHeader.setTextColor(ThemeHelper.resolveColorAttr(context, R.attr.appColorPrimary));
        txtHeader.setTextSize(12);
        txtHeader.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(txtHeader);

        TextView txtBody = new TextView(context);
        txtBody.setText(parsed.thinkingText != null ? parsed.thinkingText : "…");
        txtBody.setTextColor(ThemeHelper.resolveColorAttr(context, R.attr.appTextColorSecondary));
        txtBody.setTextSize(13);
        txtBody.setLineSpacing(3f, 1f);
        txtBody.setPadding(0, 8, 0, 0);
        txtBody.setVisibility(isExpanded ? View.VISIBLE : View.GONE);
        card.addView(txtBody);

        txtHeader.setOnClickListener(v -> {
            boolean nowExpanded = txtBody.getVisibility() != View.VISIBLE;
            txtBody.setVisibility(nowExpanded ? View.VISIBLE : View.GONE);
            txtHeader.setText(nowExpanded ? "💭 Thinking Process ▾" : "💭 Thinking Process ▸");
            if (nowExpanded) {
                expandedThinkIds.add(msgKey);
            } else {
                expandedThinkIds.remove(msgKey);
            }
        });

        container.addView(card);
    }

    private void renderMarkdown(Context context, LinearLayout container, String content) {
        if (content == null || content.isEmpty()) return;

        // Split by triple backticks for code blocks
        String[] sections = content.split("```", -1);
        for (int i = 0; i < sections.length; i++) {
            String section = sections[i];
            if (section.isEmpty()) continue;

            if (i % 2 == 1) {
                // Code section!
                addCodeBlockToLayout(context, container, section);
            } else {
                // Text section!
                addRegularTextToLayout(context, container, section);
            }
        }
    }

    private void addRegularTextToLayout(Context context, LinearLayout container, String text) {
        if (text == null || text.isEmpty()) return;
        TextView tv = new TextView(context);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tv.setLayoutParams(params);
        tv.setTextSize(15);
        tv.setLineSpacing(4f, 1f);
        tv.setTextColor(ThemeHelper.resolveColorAttr(context, R.attr.appTextColorPrimary));

        String formatted = formatMarkdownToSafeHtml(text);
        tv.setText(android.text.Html.fromHtml(formatted, android.text.Html.FROM_HTML_MODE_COMPACT));
        container.addView(tv);
    }

    /**
     * Escapes raw text to prevent HTML injection, then converts Markdown headings,
     * bullet lists, inline code, bold, italic, and strikethrough into safe HTML tags.
     */
    public static String formatMarkdownToSafeHtml(String text) {
        return formatMarkdownFromEscapedHtml(android.text.TextUtils.htmlEncode(text));
    }

    /**
     * Pure-Java Markdown formatter operating on already HTML-escaped text.
     * Protects inline code spans with placeholders before applying bold/italic/strikethrough
     * regexes so asterisks or tildes inside inline code are never corrupted.
     */
    public static String formatMarkdownFromEscapedHtml(String escaped) {
        if (escaped == null || escaped.isEmpty()) return "";
        String[] lines = escaped.split("\n", -1);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.startsWith("### ")) {
                line = "<b>" + line.substring(4) + "</b>";
            } else if (line.startsWith("## ")) {
                line = "<big><b>" + line.substring(3) + "</b></big>";
            } else if (line.startsWith("# ")) {
                line = "<big><b>" + line.substring(2) + "</b></big>";
            } else if (line.startsWith("- ") || line.startsWith("* ")) {
                line = "• " + line.substring(2);
            }
            if (i > 0) out.append("<br>");
            out.append(line);
        }

        // Extract inline code spans first so *, **, and ~~ inside code are preserved verbatim
        java.util.List<String> codeSpans = new java.util.ArrayList<>();
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("`([^`]+)`").matcher(out.toString());
        StringBuffer sb = new StringBuffer();
        while (matcher.find()) {
            int idx = codeSpans.size();
            codeSpans.add("<tt><font color=\"#9CDCFE\">" + matcher.group(1) + "</font></tt>");
            matcher.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement("\u0000CODE_" + idx + "\u0000"));
        }
        matcher.appendTail(sb);

        String formatted = sb.toString()
                .replaceAll("\\*\\*(.+?)\\*\\*", "<b>$1</b>")
                .replaceAll("~~(.+?)~~", "<s>$1</s>")
                .replaceAll("\\*(.+?)\\*", "<i>$1</i>");

        for (int i = 0; i < codeSpans.size(); i++) {
            formatted = formatted.replace("\u0000CODE_" + i + "\u0000", codeSpans.get(i));
        }
        return formatted;
    }

    private void addCodeBlockToLayout(Context context, LinearLayout container, String rawCode) {
        String code = rawCode.trim();
        String lang = "";
        int firstNewLine = code.indexOf('\n');
        if (firstNewLine > 0) {
            String potentialLang = code.substring(0, firstNewLine).trim();
            if (potentialLang.matches("^[a-zA-Z0-9+#-]+$")) {
                lang = potentialLang;
                code = code.substring(firstNewLine + 1).trim();
            }
        }

        // Parent card container
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.setMargins(0, 8, 0, 8);
        card.setLayoutParams(cardParams);
        card.setBackgroundColor(0xFF1E1F22); // Sleek editor slate-grey
        card.setPadding(16, 10, 16, 16);

        // Header (Language title + copy button)
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        header.setLayoutParams(headerParams);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, 8);

        TextView txtLang = new TextView(context);
        txtLang.setText(lang.isEmpty() ? "code" : lang);
        txtLang.setTextColor(0xFF8E918F);
        txtLang.setTextSize(11);
        txtLang.setTypeface(android.graphics.Typeface.MONOSPACE);
        LinearLayout.LayoutParams langParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        txtLang.setLayoutParams(langParams);
        header.addView(txtLang);

        TextView btnCopy = new TextView(context);
        btnCopy.setText("Copy");
        btnCopy.setTextColor(0xFFD1E4FF);
        btnCopy.setTextSize(11);
        btnCopy.setPadding(8, 4, 8, 4);
        btnCopy.setClickable(true);
        btnCopy.setFocusable(true);

        final String finalCode = code;
        btnCopy.setOnClickListener(v -> {
            android.content.ClipboardManager clipboard = (android.content.ClipboardManager) 
                    context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                android.content.ClipData clip = android.content.ClipData.newPlainText("Copied Code", finalCode);
                clipboard.setPrimaryClip(clip);
                Toast.makeText(context, "Code copied to clipboard!", Toast.LENGTH_SHORT).show();
            }
        });
        header.addView(btnCopy);
        card.addView(header);

        // Code code block
        TextView tvCode = new TextView(context);
        tvCode.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        tvCode.setText(code);
        tvCode.setTextColor(0xFFE2E2E2);
        tvCode.setTextSize(13);
        tvCode.setTypeface(android.graphics.Typeface.MONOSPACE);
        tvCode.setHorizontallyScrolling(true);
        tvCode.setPadding(0, 4, 0, 0);
        card.addView(tvCode);

        container.addView(card);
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
        ImageButton btnEditMessage;

        UserViewHolder(View itemView) {
            super(itemView);
            txtUserMessage    = itemView.findViewById(R.id.txt_user_message);
            txtUserTime       = itemView.findViewById(R.id.txt_user_time);
            imgUserAttachment = itemView.findViewById(R.id.img_user_attachment);
            btnEditMessage    = itemView.findViewById(R.id.btn_edit_message);
        }
    }

    static class AiViewHolder extends RecyclerView.ViewHolder {
        LinearLayout layoutMessageBody;
        TextView txtAiTime;
        TextView txtAiMeta;
        ImageButton btnCopyMessage;
        ImageButton btnTts;
        ImageButton btnRegenerate;

        AiViewHolder(View itemView) {
            super(itemView);
            layoutMessageBody = itemView.findViewById(R.id.layout_message_body);
            txtAiTime         = itemView.findViewById(R.id.txt_system_time);
            txtAiMeta         = itemView.findViewById(R.id.txt_ai_meta);
            btnCopyMessage    = itemView.findViewById(R.id.btn_copy_message);
            btnTts            = itemView.findViewById(R.id.btn_tts);
            btnRegenerate     = itemView.findViewById(R.id.btn_regenerate);
        }
    }
}