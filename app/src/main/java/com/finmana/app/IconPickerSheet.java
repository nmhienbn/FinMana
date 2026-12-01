package com.finmana.app;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.finmana.app.data.CategoryIconSet;
import com.finmana.app.data.CategoryVisuals;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Searchable, sectioned grid of every Lucide category icon. */
public class IconPickerSheet extends BottomSheetDialogFragment {
    public interface OnIconPickedListener {
        void onIconPicked(String iconKey);
    }

    private static final String ARG_SELECTED = "selected_icon";
    private static final String ARG_COLOR = "category_color";
    private static final String ARG_NAME = "category_name";
    private static final int SPAN_COUNT = 6;
    private static final int TYPE_HEADER = 0;
    private static final int TYPE_ICON = 1;

    private final List<Row> rows = new ArrayList<>();
    private String selectedKey;
    private String selectedColor;
    private String categoryName;
    private IconAdapter adapter;

    public static IconPickerSheet newInstance(String selectedKey, String colorKey,
                                               String categoryName) {
        IconPickerSheet sheet = new IconPickerSheet();
        Bundle args = new Bundle();
        args.putString(ARG_SELECTED, selectedKey);
        args.putString(ARG_COLOR, colorKey);
        args.putString(ARG_NAME, categoryName);
        sheet.setArguments(args);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_icon_picker, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle args = requireArguments();
        categoryName = args.getString(ARG_NAME, "");
        selectedColor = args.getString(ARG_COLOR, "");
        selectedKey = CategoryVisuals.iconKeyFor(args.getString(ARG_SELECTED), categoryName);

        RecyclerView recycler = view.findViewById(R.id.recyclerCategoryIcons);
        GridLayoutManager layout = new GridLayoutManager(requireContext(), SPAN_COUNT);
        layout.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return rows.get(position).header ? SPAN_COUNT : 1;
            }
        });
        recycler.setLayoutManager(layout);
        adapter = new IconAdapter();
        recycler.setAdapter(adapter);
        rebuildRows("");

        TextInputEditText search = view.findViewById(R.id.editCategoryIconSearch);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                rebuildRows(s.toString());
            }
        });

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

    private void rebuildRows(String query) {
        rows.clear();
        for (CategoryIconSet.Section section : CategoryIconSet.sections()) {
            List<String> matching = new ArrayList<>();
            for (String key : section.keys()) {
                if (CategoryIconSet.matches(key, query)) matching.add(key);
            }
            if (matching.isEmpty()) continue;
            rows.add(Row.header(isEnglish()
                ? section.englishTitle() : section.vietnameseTitle()));
            for (String key : matching) rows.add(Row.icon(key));
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private boolean isEnglish() {
        Locale locale = getResources().getConfiguration().getLocales().get(0);
        return Locale.ENGLISH.getLanguage().equals(locale.getLanguage());
    }

    private void pick(String key) {
        if (getParentFragment() instanceof OnIconPickedListener) {
            ((OnIconPickedListener) getParentFragment()).onIconPicked(key);
        } else if (getActivity() instanceof OnIconPickedListener) {
            ((OnIconPickedListener) getActivity()).onIconPicked(key);
        }
        dismiss();
    }

    private static final class Row {
        final boolean header;
        final String title;
        final String key;

        private Row(boolean header, String title, String key) {
            this.header = header;
            this.title = title;
            this.key = key;
        }

        static Row header(String title) { return new Row(true, title, null); }
        static Row icon(String key) { return new Row(false, null, key); }
    }

    private final class IconAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override
        public int getItemViewType(int position) {
            return rows.get(position).header ? TYPE_HEADER : TYPE_ICON;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            if (viewType == TYPE_HEADER) {
                return new HeaderHolder(inflater.inflate(
                    R.layout.item_icon_picker_header, parent, false));
            }
            return new IconHolder(inflater.inflate(R.layout.item_icon_choice, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Row row = rows.get(position);
            if (row.header) {
                ((HeaderHolder) holder).title.setText(row.title);
                return;
            }
            IconHolder iconHolder = (IconHolder) holder;
            CategoryIcon.bindPreview(iconHolder.icon, categoryName, row.key, selectedColor);
            if (!row.key.equals(selectedKey)) iconHolder.icon.setBackground(null);
            iconHolder.itemView.setSelected(row.key.equals(selectedKey));
            iconHolder.itemView.setContentDescription(getString(
                R.string.category_icon_choice_description, row.key));
            iconHolder.itemView.setOnClickListener(v -> pick(row.key));
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }

    private static final class HeaderHolder extends RecyclerView.ViewHolder {
        final TextView title;

        HeaderHolder(View view) {
            super(view);
            title = view.findViewById(R.id.textIconSectionTitle);
        }
    }

    private static final class IconHolder extends RecyclerView.ViewHolder {
        final ImageView icon;

        IconHolder(View view) {
            super(view);
            icon = view.findViewById(R.id.imageIconChoice);
        }
    }
}
