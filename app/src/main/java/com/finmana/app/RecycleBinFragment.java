package com.finmana.app;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.finmana.app.data.MoneyTransaction;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

public class RecycleBinFragment extends Fragment {
    private MainViewModel viewModel;
    private RecycleBinAdapter adapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_recycle_bin, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        View emptyView = view.findViewById(R.id.textEmpty);
        RecyclerView recyclerView = view.findViewById(R.id.recyclerRecycleBin);
        view.findViewById(R.id.buttonEmptyRecycleBin).setOnClickListener(v ->
            requireActivity().getOnBackPressedDispatcher().onBackPressed());
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new RecycleBinAdapter(new RecycleBinAdapter.Listener() {
            @Override public void onRestore(MoneyTransaction tx) {
                viewModel.restore(tx);
            }

            @Override public void onPermanentDelete(MoneyTransaction tx) {
                new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Xóa vĩnh viễn?")
                    .setMessage("Không thể khôi phục giao dịch này.")
                    .setPositiveButton("Xóa", (d, w) -> viewModel.permanentDelete(tx))
                    .setNegativeButton("Hủy", null)
                    .show();
            }
        });
        recyclerView.setAdapter(adapter);

        viewModel.deletedParts.observe(getViewLifecycleOwner(), list -> {
            if (list != null) adapter.setParts(list);
        });
        viewModel.deletedTransactions.observe(getViewLifecycleOwner(), list -> {
            if (list != null) {
                adapter.setItems(list);
                boolean empty = list.isEmpty();
                emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
                recyclerView.setVisibility(empty ? View.GONE : View.VISIBLE);
                if (getActivity() instanceof RecycleBinActivity) {
                    ((RecycleBinActivity) getActivity()).setRecycleBinEmpty(empty);
                }
            }
        });
    }

    void confirmEmptyRecycleBin() {
        if (adapter == null || adapter.getItemCount() == 0) return;
        List<MoneyTransaction> transactions = adapter.getItemsSnapshot();
        new MaterialAlertDialogBuilder(requireContext())
            .setTitle("Dọn sạch thùng rác?")
            .setMessage("Toàn bộ giao dịch sẽ bị xóa vĩnh viễn và không thể khôi phục.")
            .setPositiveButton("Dọn sạch", (dialog, which) -> {
                for (MoneyTransaction transaction : transactions) {
                    viewModel.permanentDelete(transaction);
                }
            })
            .setNegativeButton("Hủy", null)
            .show();
    }

    static class RecycleBinAdapter extends RecyclerView.Adapter<RecycleBinAdapter.VH> {
        private List<MoneyTransaction> items = new ArrayList<>();
        private final java.util.Map<String, List<MoneyTransaction>> parts = new java.util.HashMap<>();
        private final Listener listener;

        interface Listener {
            void onRestore(MoneyTransaction tx);
            void onPermanentDelete(MoneyTransaction tx);
        }

        RecycleBinAdapter(Listener listener) {
            this.listener = listener;
        }

        void setItems(List<MoneyTransaction> items) {
            this.items = new ArrayList<>(items);
            notifyDataSetChanged();
        }

        void setParts(List<MoneyTransaction> deletedParts) {
            parts.clear();
            for (MoneyTransaction part : deletedParts) {
                parts.computeIfAbsent(part.parentSyncId, ignored -> new ArrayList<>()).add(part);
            }
            notifyDataSetChanged();
        }

        List<MoneyTransaction> getItemsSnapshot() {
            return new ArrayList<>(items);
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_recycle_bin, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            MoneyTransaction tx = items.get(position);
            TransactionRowBinder.bind(holder.itemView, tx, true, parts.get(tx.syncId));
            holder.buttonRestore.setOnClickListener(v -> listener.onRestore(tx));
            holder.buttonPermanentDelete.setOnClickListener(v -> listener.onPermanentDelete(tx));
            holder.itemView.setOnClickListener(v ->
                new MaterialAlertDialogBuilder(holder.itemView.getContext())
                    .setTitle(tx.category)
                    .setMessage("Khôi phục hay xóa vĩnh viễn?")
                    .setPositiveButton("Khôi phục", (d, w) -> listener.onRestore(tx))
                    .setNegativeButton("Xóa vĩnh viễn", (d, w) -> listener.onPermanentDelete(tx))
                    .setNeutralButton("Hủy", null)
                    .show());
        }

        @Override public int getItemCount() { return items.size(); }

        static class VH extends RecyclerView.ViewHolder {
            final View buttonRestore;
            final View buttonPermanentDelete;

            VH(View view) {
                super(view);
                buttonRestore = view.findViewById(R.id.buttonRestoreTransaction);
                buttonPermanentDelete = view.findViewById(R.id.buttonDeleteForeverTransaction);
            }
        }
    }
}
