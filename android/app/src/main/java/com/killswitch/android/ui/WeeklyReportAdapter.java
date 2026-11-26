package com.killswitch.android.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.killswitch.android.R;
import com.killswitch.android.data.model.WeeklyAppSummary;
import com.killswitch.android.service.DurationFormatter;

import java.util.ArrayList;
import java.util.List;

public class WeeklyReportAdapter extends RecyclerView.Adapter<WeeklyReportAdapter.ViewHolder> {
    private List<WeeklyAppSummary> items = new ArrayList<>();

    public void submitList(List<WeeklyAppSummary> summaries) {
        this.items = new ArrayList<>(summaries);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_weekly_summary, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        WeeklyAppSummary s = items.get(position);
        holder.tvAppName.setText(s.app().displayName());
        holder.tvPackage.setText(s.app().packageName());
        holder.tvTotal.setText("7d Total: " + DurationFormatter.formatSeconds(s.totalSeconds()));
        holder.tvBudget.setText("Daily Budget: " + DurationFormatter.formatMinutesCompact(s.rule().dailyBudgetSeconds()));
        holder.tvDaysOver.setText("Days Over: " + s.daysExceeded() + " / 7");
        holder.tvViolations.setText("Enforcements: " + s.violationCount());
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvAppName;
        final TextView tvPackage;
        final TextView tvTotal;
        final TextView tvBudget;
        final TextView tvDaysOver;
        final TextView tvViolations;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvAppName = itemView.findViewById(R.id.tvWeeklyAppName);
            tvPackage = itemView.findViewById(R.id.tvWeeklyPackage);
            tvTotal = itemView.findViewById(R.id.tvWeeklyTotal);
            tvBudget = itemView.findViewById(R.id.tvWeeklyBudget);
            tvDaysOver = itemView.findViewById(R.id.tvWeeklyDaysOver);
            tvViolations = itemView.findViewById(R.id.tvWeeklyViolations);
        }
    }
}
