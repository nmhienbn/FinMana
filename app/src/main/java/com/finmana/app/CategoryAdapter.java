package com.finmana.app;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.finmana.app.data.Category;
import com.finmana.app.data.TransactionType;

import java.util.ArrayList;
import java.util.List;

/** Two-column card grid used by category management. */
final class CategoryAdapter extends RecyclerView.Adapter<CategoryAdapter.Holder> {
    interface OnCategoryClickListener {
        void onCategoryClick(Category category, int usageCount);
    }

    static final class Entry {
        final Category category;
        final int usageCount;
        final long monthExpense;

        Entry(Category category, int usageCount, long monthExpense) {
            this.category = category;
            this.usageCount = usageCount;
            this.monthExpense = monthExpense;
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    private final OnCategoryClickListener listener;

    CategoryAdapter(OnCategoryClickListener listener) {
        this.listener = listener;
        setHasStableIds(true);
    }

    void submit(List<Entry> updated) {
        entries.clear();
        entries.addAll(updated);
        notifyDataSetChanged();
    }

    @Override
    public long getItemId(int position) {
        Category category = entries.get(position).category;
        return category.id != 0 ? category.id : category.name.hashCode();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
            .inflate(R.layout.item_category_card, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        Entry entry = entries.get(position);
        Category category = entry.category;
        CategoryIcon.bind(holder.avatar, category.name);
        holder.name.setText(DisplayLabels.category(holder.itemView.getContext(), category.name));
        String count = holder.itemView.getResources().getQuantityString(
            R.plurals.transaction_count, entry.usageCount, entry.usageCount);
        holder.subtitle.setText(entry.monthExpense == 0 ? count
            : holder.itemView.getResources().getQuantityString(
                R.plurals.category_transaction_month_summary, entry.usageCount,
                entry.usageCount, MoneyFormat.format(entry.monthExpense)));
        if (Category.TYPE_ALL.equals(category.typeStr)) {
            holder.scope.setVisibility(View.GONE);
        } else {
            holder.scope.setText(category.appliesTo(TransactionType.INCOME)
                && !category.appliesTo(TransactionType.EXPENSE)
                ? R.string.transaction_income : R.string.transaction_expense);
            holder.scope.setVisibility(View.VISIBLE);
        }
        holder.itemView.setOnClickListener(v -> listener.onCategoryClick(category, entry.usageCount));
    }

    @Override
    public int getItemCount() {
        return entries.size();
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final TextView avatar;
        final TextView name;
        final TextView subtitle;
        final TextView scope;

        Holder(View view) {
            super(view);
            avatar = view.findViewById(R.id.textCategoryCardAvatar);
            name = view.findViewById(R.id.textCategoryCardName);
            subtitle = view.findViewById(R.id.textCategoryCardSubtitle);
            scope = view.findViewById(R.id.textCategoryCardScope);
        }
    }
}
