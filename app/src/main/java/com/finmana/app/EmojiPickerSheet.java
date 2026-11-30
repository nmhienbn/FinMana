package com.finmana.app;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.Arrays;
import java.util.List;

/** Finance-focused shortcuts followed by the complete AndroidX emoji picker. */
public class EmojiPickerSheet extends BottomSheetDialogFragment {
    public interface OnEmojiPickedListener {
        void onEmojiPicked(String emoji);
    }

    private static final List<String> SUGGESTIONS = Arrays.asList(
        "🍜", "🍚", "🧋", "☕", "🍺", "🍰",
        "🛵", "🚕", "🚌", "⛽", "🅿️", "✈️",
        "🏠", "💡", "💧", "🔥", "📶", "🧾",
        "🛍️", "👕", "👟", "💄", "🛒",
        "💊", "🏥", "🏸", "🧘",
        "🎮", "🎬", "🎵", "📚", "🎓",
        "👫", "👨‍👩‍👧", "🧸", "🐶", "🎁",
        "💼", "💰", "💸", "💳", "📈", "🐷", "🤝", "🏦"
    );

    @Nullable
    private OnEmojiPickedListener listener;

    public EmojiPickerSheet setOnEmojiPickedListener(OnEmojiPickedListener listener) {
        this.listener = listener;
        return this;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_emoji_picker, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        RecyclerView suggestions = view.findViewById(R.id.recyclerEmojiSuggestions);
        suggestions.setLayoutManager(new GridLayoutManager(requireContext(), 6));
        suggestions.setAdapter(new SuggestionAdapter());
        suggestions.setHasFixedSize(true);

        androidx.emoji2.emojipicker.EmojiPickerView picker = view.findViewById(R.id.emojiPicker);
        picker.setOnEmojiPickedListener(item -> pick(item.getEmoji()));

        ViewCompat.setOnApplyWindowInsetsListener(view, (target, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            target.setPadding(target.getPaddingLeft(), target.getPaddingTop(),
                target.getPaddingRight(), bars.bottom);
            return windowInsets;
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        if (!(getDialog() instanceof BottomSheetDialog)) return;
        BottomSheetDialog dialog = (BottomSheetDialog) getDialog();
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            int height = Math.round(getResources().getDisplayMetrics().heightPixels * 0.85f);
            ViewGroup.LayoutParams params = sheet.getLayoutParams();
            params.height = height;
            sheet.setLayoutParams(params);
            BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
            behavior.setPeekHeight(height);
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
    }

    private void pick(String emoji) {
        if (listener != null) {
            listener.onEmojiPicked(emoji);
        } else if (getParentFragment() instanceof OnEmojiPickedListener) {
            ((OnEmojiPickedListener) getParentFragment()).onEmojiPicked(emoji);
        } else if (getActivity() instanceof OnEmojiPickedListener) {
            ((OnEmojiPickedListener) getActivity()).onEmojiPicked(emoji);
        }
        dismiss();
    }

    private final class SuggestionAdapter extends RecyclerView.Adapter<SuggestionHolder> {
        @NonNull
        @Override
        public SuggestionHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_emoji_suggestion, parent, false);
            return new SuggestionHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull SuggestionHolder holder, int position) {
            String emoji = SUGGESTIONS.get(position);
            holder.text.setText(emoji);
            holder.itemView.setContentDescription(getString(
                R.string.category_emoji_choice_description, emoji));
            holder.itemView.setOnClickListener(v -> pick(emoji));
        }

        @Override
        public int getItemCount() {
            return SUGGESTIONS.size();
        }
    }

    private static final class SuggestionHolder extends RecyclerView.ViewHolder {
        final TextView text;

        SuggestionHolder(View view) {
            super(view);
            text = view.findViewById(R.id.textEmojiSuggestion);
        }
    }
}
