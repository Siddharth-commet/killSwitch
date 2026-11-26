package com.killswitch.android.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.killswitch.android.R;
import com.killswitch.android.data.model.Violation;
import com.killswitch.android.data.model.ViolationAction;
import com.killswitch.android.service.DurationFormatter;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ViolationsAdapter extends RecyclerView.Adapter<ViolationsAdapter.ViewHolder> {
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private List<Violation> items = new ArrayList<>();
    private Map<Long, String> appNames = new HashMap<>();

    public void submitData(List<Violation> violations, Map<Long, String> names) {
        this.items = new ArrayList<>(violations);
        this.appNames = new HashMap<>(names);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_violation, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Violation v = items.get(position);
        Context ctx = holder.itemView.getContext();

        holder.tvApp.setText(appNames.getOrDefault(v.applicationId(), "App #" + v.applicationId()));
        holder.tvAction.setText(v.actionTaken().name());
        holder.tvTime.setText(TIME_FMT.format(v.occurredAt().atZone(ZoneId.systemDefault())));
        holder.tvDetails.setText(
                "Used " + DurationFormatter.formatSeconds(v.usedSeconds())
                        + " / " + DurationFormatter.formatMinutesCompact(v.budgetSeconds())
                        + (v.details() != null ? " — " + v.details() : "")
        );

        if (v.actionTaken() == ViolationAction.WARNED) {
            holder.tvAction.setTextColor(ContextCompat.getColor(ctx, R.color.ks_amber));
        } else {
            holder.tvAction.setTextColor(ContextCompat.getColor(ctx, R.color.ks_red));
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvApp;
        final TextView tvAction;
        final TextView tvTime;
        final TextView tvDetails;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvApp = itemView.findViewById(R.id.tvViolationApp);
            tvAction = itemView.findViewById(R.id.tvViolationAction);
            tvTime = itemView.findViewById(R.id.tvViolationTime);
            tvDetails = itemView.findViewById(R.id.tvViolationDetails);
        }
    }
}
