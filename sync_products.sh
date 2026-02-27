#!/bin/bash
# 同步手机上的商品数据到电脑

ADB=~/Library/Android/sdk/platform-tools/adb

echo "正在从手机同步商品数据..."

# 从 App 私有目录拉取 CSV 文件
$ADB exec-out "run-as com.example.voiceassistant cat /data/data/com.example.voiceassistant/files/products_backup.csv" > phone_products.csv 2>/dev/null

if [ -s phone_products.csv ]; then
    COUNT=$(wc -l < phone_products.csv)
    echo "✅ 同步成功！共 $((COUNT-1)) 个商品"
    echo "📁 文件保存到: $(pwd)/phone_products.csv"
    
    # 同时更新项目中的预置数据
    cp phone_products.csv sample_products.csv
    cp phone_products.csv app/src/main/assets/preset_products.csv
    echo "📁 已更新项目预置数据"
else
    echo "❌ 同步失败"
    echo "请先在手机 App 上点击导出按钮"
fi
