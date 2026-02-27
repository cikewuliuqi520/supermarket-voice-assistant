#!/bin/bash
# 自动同步脚本 - 每次手机导出后自动同步到项目

ADB=~/Library/Android/sdk/platform-tools/adb

sync_data() {
    $ADB exec-out "run-as com.example.voiceassistant cat /data/data/com.example.voiceassistant/files/products_backup.csv" > phone_products.csv 2>/dev/null
    
    if [ -s phone_products.csv ]; then
        COUNT=$(wc -l < phone_products.csv)
        cp phone_products.csv sample_products.csv
        cp phone_products.csv app/src/main/assets/preset_products.csv
        echo "[$(date '+%H:%M:%S')] ✅ 同步成功！共 $((COUNT-1)) 个商品"
    fi
}

echo "🔄 自动同步已启动，监听手机数据变化..."
echo "   按 Ctrl+C 停止"
echo ""

# 每5秒检查一次
while true; do
    sync_data
    sleep 5
done
