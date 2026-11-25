package com.fuwuhyx.campusledger.adapter;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.model.Record;
import com.fuwuhyx.campusledger.util.CategoryIconHelper;
import com.fuwuhyx.campusledger.util.MoneyUtil;

import java.util.ArrayList;
import java.util.List;

/** 记账记录列表适配器，收入绿色加号、支出红色减号。 */
public class RecordListAdapter extends BaseAdapter {

    private final Context mContext;
    private final List<Record> mRecords;
    private final LayoutInflater mInflater;

    public RecordListAdapter(Context context, List<Record> records) {
        mContext = context;
        mRecords = new ArrayList<>(records);
        mInflater = LayoutInflater.from(context);
    }

    public void setData(List<Record> records) {
        mRecords.clear();
        mRecords.addAll(records);
        notifyDataSetChanged();
    }

    /** 分页加载时追加数据，保留已加载内容与滚动位置 */
    public void appendData(List<Record> records) {
        mRecords.addAll(records);
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return mRecords.size();
    }

    @Override
    public Record getItem(int position) {
        return mRecords.get(position);
    }

    @Override
    public long getItemId(int position) {
        return getItem(position).getId();
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = mInflater.inflate(R.layout.item_record, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }
        Record record = getItem(position);
        holder.ivCategoryIcon.setImageResource(
                CategoryIconHelper.iconFor(record.getCategoryName()));
        holder.tvCategory.setText(
                TextUtils.isEmpty(record.getCategoryName()) ? "未知" : record.getCategoryName());
        boolean income = record.getType() == Record.TYPE_INCOME;
        int color = ContextCompat.getColor(mContext,
                income ? R.color.cl_income : R.color.cl_expense);
        holder.tvAmount.setTextColor(color);
        holder.tvAmount.setText((income ? "+" : "-") + "¥" + MoneyUtil.fenToYuan(record.getAmount()));
        String date = record.getRecordDate() == null ? "" : record.getRecordDate();
        // 卡片内省略年份，避免与支付方式挤在一行
        if (date.length() >= 10) {
            date = date.substring(5);
        }
        StringBuilder meta = new StringBuilder(date);
        if (!TextUtils.isEmpty(record.getRecordTime())) {
            meta.append(" ").append(record.getRecordTime());
        }
        if (!TextUtils.isEmpty(record.getPaymentMethod())) {
            meta.append(" · ").append(record.getPaymentMethod());
        }
        if (meta.length() == 0) {
            meta.append("时间未记录");
        }
        holder.tvDate.setText(meta.toString());
        boolean hasRemark = !TextUtils.isEmpty(record.getRemark());
        holder.tvRemark.setVisibility(hasRemark ? View.VISIBLE : View.GONE);
        holder.tvRemark.setText(hasRemark ? record.getRemark() : "");
        return convertView;
    }

    private static class ViewHolder {
        final ImageView ivCategoryIcon;
        final TextView tvCategory;
        final TextView tvAmount;
        final TextView tvDate;
        final TextView tvRemark;

        ViewHolder(View view) {
            ivCategoryIcon = view.findViewById(R.id.iv_category_icon);
            tvCategory = view.findViewById(R.id.tv_category);
            tvAmount = view.findViewById(R.id.tv_amount);
            tvDate = view.findViewById(R.id.tv_date);
            tvRemark = view.findViewById(R.id.tv_remark);
        }
    }
}
