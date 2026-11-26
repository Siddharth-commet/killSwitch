package com.killswitch.android.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.killswitch.android.R;
import com.killswitch.android.data.model.InstalledAndroidApp;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class InstalledAppsAdapter extends RecyclerView.Adapter<InstalledAppsAdapter.ViewHolder> {
    public interface OnAppClickListener {
        void onAppSelected(InstalledAndroidApp app);
    }

    private final OnAppClickListener listener;
    private List<InstalledAndroidApp> items = new ArrayList<>();
    private Set<String> watchedPackages = new HashSet<>();

    public InstalledAppsAdapter(OnAppClickListener listener) {
        this.listener = listener;
    }

    public void submitList(List<InstalledAndroidApp> apps, Set<String> watched) {
        this.items = new ArrayList<>(apps);
        this.watchedPackages = new HashSet<>(watched);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_installed_app, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        InstalledAndroidApp app = items.get(position);
        Context ctx = holder.itemView.getContext();

        holder.tvName.setText(app.displayName());
        holder.tvPackage.setText(app.packageName());
        if (app.icon() != null) {
            holder.ivIcon.setImageDrawable(app.icon());
        } else {
            holder.ivIcon.setImageResource(R.drawable.ic_killswitch);
        }

        boolean inWatchlist = watchedPackages.contains(app.packageName());
        if (inWatchlist) {
            holder.tvBadge.setText("In Watchlist");
            holder.tvBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.ks_blue_soft));
            holder.tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.ks_blue));
        } else {
            holder.tvBadge.setText("Add");
            holder.tvBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.ks_green_soft));
            holder.tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.ks_green));
        }

        holder.itemView.setOnClickListener(v -> listener.onAppSelected(app));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivIcon;
        final TextView tvName;
        final TextView tvPackage;
        final TextView tvBadge;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivIcon = itemView.findViewById(R.id.ivAppIcon);
            tvName = itemView.findViewById(R.id.tvInstalledName);
            tvPackage = itemView.findViewById(R.id.tvInstalledPackage);
            tvBadge = itemView.findViewById(R.id.tvInstalledBadge);
        }
    }
}
