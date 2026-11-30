package com.finmana.app;

import android.content.Context;
import android.widget.ArrayAdapter;
import android.widget.Filter;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * ArrayAdapter cho Exposed Dropdown Menu (AutoCompleteTextView) không lọc danh sách
 * theo text đang nhập — khi mở dropdown luôn hiển thị toàn bộ lựa chọn.
 */
public class NonFilteringArrayAdapter<T> extends ArrayAdapter<T> {

    private final List<T> items;

    public NonFilteringArrayAdapter(@NonNull Context context, int resource, @NonNull List<T> items) {
        super(context, resource, items);
        this.items = items;
    }

    @NonNull
    @Override
    public Filter getFilter() {
        return new Filter() {
            @Override
            protected FilterResults performFiltering(CharSequence constraint) {
                FilterResults results = new FilterResults();
                results.values = new ArrayList<>(items);
                results.count = items.size();
                return results;
            }

            @Override
            protected void publishResults(CharSequence constraint, FilterResults results) {
                if (results != null && results.count > 0) {
                    notifyDataSetChanged();
                } else {
                    notifyDataSetInvalidated();
                }
            }
        };
    }
}
