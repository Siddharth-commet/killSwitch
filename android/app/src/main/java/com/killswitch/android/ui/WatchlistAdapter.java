package com.killswitch.android.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.killswitch.android.R;
import com.killswitch.android.data.model.AppState;
import com.killswitch.android.data.model.AppStatus;
import com.killswitch.android.service.DurationFormatter;

import java.util.ArrayList;
import java.util.List;

public class WatchlistAdapter extends RecyclerView.Adapter<WatchlistAdapter.ViewHolder> {
    public interface Listener {
        void onToggleEnabled(AppStatus status);

        void onEdit(AppStatus status);

        void onDelete(AppStatus status);
    }

    private final Listener listener;
    private List<AppStatus> items = new ArrayList<>();

    public WatchlistAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submitList(List<AppStatus> list) {
        this.items = new ArrayList<>(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_watched_app, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AppStatus s = items.get(position);
        Context ctx = holder.itemView.getContext();

        holder.tvAppName.setText(s.app().displayName());
        holder.tvPackageName.setText(s.app().packageName());
        holder.tvUsageSummary.setText(
                DurationFormatter.formatSeconds(s.todayUsedSeconds())
                        + " / " + DurationFormatter.formatMinutesCompact(s.rule().dailyBudgetSeconds())
                        + " (" + String.format("%.0f%%", s.percentUsed()) + ")"
        );
        holder.progressBudget.setProgress((int) Math.round(s.percentUsed()));

        AppState state = s.state();
        holder.tvStateBadge.setText(state.name());
        applyBadgeStyle(ctx, holder.tvStateBadge, state);

        holder.btnToggleRule.setText(s.rule().enabled() ? "Disable" : "Enable");
        holder.btnToggleRule.setOnClickListener(v -> listener.onToggleEnabled(s));
        holder.btnEditRule.setOnClickListener(v -> listener.onEdit(s));
        holder.btnDeleteRule.setOnClickListener(v -> listener.onDelete(s));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private static void applyBadgeStyle(Context ctx, TextView badge, AppState state) {
        switch (state) {
            case FOREGROUND -> {
                badge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.ks_blue_soft));
                badge.setTextColor(ContextCompat.getColor(ctx, R.color.ks_blue));
            }
            case WARNING -> {
                badge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.ks_amber_soft));
                badge.setTextColor(ContextCompat.getColor(ctx, R.color.ks_amber));
            }
            case EXHAUSTED -> {
                badge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.ks_red_soft));
                badge.setTextColor(ContextCompat.getColor(ctx, R.color.ks_red));
            }
            default -> {
                badge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.ks_gray_soft));
                badge.setTextColor(ContextCompat.getColor(ctx, R.color.ks_gray));
            }
        }
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvAppName;
        final TextView tvPackageName;
        final TextView tvStateBadge;
        final TextView tvUsageSummary;
        final ProgressBar progressBudget;
        final Button btnToggleRule;
        final Button btnEditRule;
        final Button btnDeleteRule;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvAppName = itemView.findViewById(R.id.tvAppName);
            tvPackageName = itemView.findViewById(R.id.tvPackageName);
            tvStateBadge = itemView.findViewById(R.id.tvStateBadge);
            tvUsageSummary = itemView.findViewById(R.id.tvUsageSummary);
            progressBudget = itemView.findViewById(R.id.progressBudget);
            btnToggleRule = itemView.findViewById(R.id.btnToggleRule);
            btnEditRule = itemView.findViewById(R.id.btnEditRule);
            btnDeleteRule = itemView.findViewById(R.id.btnDeleteRule);
        }
    }
}
