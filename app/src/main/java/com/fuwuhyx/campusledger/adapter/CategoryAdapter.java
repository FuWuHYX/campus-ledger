package com.fuwuhyx.campusledger.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.model.Category;

import java.util.ArrayList;
import java.util.List;

/** 分类列表适配器：默认分类只展示，自定义分类提供编辑/删除。 */
public class CategoryAdapter extends BaseAdapter {

    public interface Listener {
        void onEdit(Category category);

        void onDelete(Category category);
    }

    private final Context mContext;
    private final List<Category> mCategories = new ArrayList<>();
    private final LayoutInflater mInflater;
    private final Listener mListener;

    public CategoryAdapter(Context context, Listener listener) {
        mContext = context;
        mInflater = LayoutInflater.from(context);
        mListener = listener;
    }

    public void setData(List<Category> categories) {
        mCategories.clear();
        mCategories.addAll(categories);
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return mCategories.size();
    }

    @Override
    public Category getItem(int position) {
        return mCategories.get(position);
    }

    @Override
    public long getItemId(int position) {
        return getItem(position).getId();
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = mInflater.inflate(R.layout.item_category, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }
        Category category = getItem(position);

        int dotColor = ContextCompat.getColor(mContext,
                category.getType() == Category.TYPE_INCOME
                        ? R.color.cl_income : R.color.cl_expense);
        // mutate 避免共享 ConstantState 导致复用项颜色串色
        holder.dot.getBackground().mutate().setTint(dotColor);

        holder.tvName.setText(category.getName());
        holder.tvTag.setText(category.isDefault() ? "默认" : "自定义");

        boolean custom = !category.isDefault();
        holder.btnEdit.setVisibility(custom ? View.VISIBLE : View.GONE);
        holder.btnDelete.setVisibility(custom ? View.VISIBLE : View.GONE);
        if (custom) {
            holder.btnEdit.setOnClickListener(v -> mListener.onEdit(category));
            holder.btnDelete.setOnClickListener(v -> mListener.onDelete(category));
        } else {
            holder.btnEdit.setOnClickListener(null);
            holder.btnDelete.setOnClickListener(null);
        }
        return convertView;
    }

    private static class ViewHolder {
        final View dot;
        final TextView tvName;
        final TextView tvTag;
        final TextView btnEdit;
        final TextView btnDelete;

        ViewHolder(View view) {
            dot = view.findViewById(R.id.dot_category);
            tvName = view.findViewById(R.id.tv_category_name);
            tvTag = view.findViewById(R.id.tv_category_tag);
            btnEdit = view.findViewById(R.id.btn_category_edit);
            btnDelete = view.findViewById(R.id.btn_category_delete);
        }
    }
}
