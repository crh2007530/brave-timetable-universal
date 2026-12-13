# 西工吃喝玩乐

服务读取运营方核对过的店铺目录，用 SQLite 保存评价、审核状态和举报。使用 Python 3.11 或更新版本。

## 店铺目录

~~~json
{"name":"西工吃喝玩乐","shops":[]}
~~~

每家店用固定的 id，支持小写字母、数字、下划线与连字符。必填 name、category、area。area 是校区、校门附近或街区，walkFrom 是步行估算的起点。填了 walkMinutes 时要同时填写 walkFrom。address 填高德上能够搜索的地址，hours 填确认过的营业时间，averageYuan 用字符串表示估计人均开销。promoted 设为 true 时显示在有「商家推广」标记的独立位置。普通店铺仍按当前筛选和排序规则展示。

| 分类 | category |
| --- | --- |
| 餐饮 | food |
| 奶茶咖啡 | drinks |
| 美甲 | nails |
| 理发店 | hair |
| 网吧 | internet_cafe |
| 棋牌 | chess_cards |
| 台球 | billiards |
| 拼豆 | beads |
| 桌游 | board_games |
| 电玩 | arcade |
| KTV | ktv |
| 运动 | sports |
| 其他 | other |

deals 是一组条款一致的团购项目。每项传 title、terms 与 offers。terms 写清商品、适用时段、人数和限制。同一项下的美团或大众点评使用 meituan，抖音使用 douyin。每渠道最多一个 HTTPS 链接。核对价格后一起填 priceYuan、checkedOn 和 validUntil，日期格式 YYYY-MM-DD。没有核对过的价格时留空三项，客户端会提供渠道链接。过期价格停止参与比较，支付在对应平台完成。步行时间由运营方维护，App 调用高德搜索时发送店名和地址。参考[高德 URI API](https://lbs.amap.com/api/uri-api/guide/search/search)。

## 启动与手机网页后台

~~~sh
python3 server/campus_guide.py \
  --catalog campus-shops.json \
  --database campus-reviews.sqlite3 \
  --media-dir media \
  --admin-token 换成你的强口令 \
  --port 8091
~~~

传入 `--admin-token` 后，打开 `https://你的域名/admin`（手机或电脑浏览器均可）即可直接可视化录入/编辑店铺、手机拍照上传封面和环境实拍图（托管在 `/media/...`）、配置「课表专属到店福利」与广告位到期日（`promotedUntil`，到期自动下线）、查看每家店的 7/30 天推广战报（曝光/进店/导航/团购/亮屏福利）一键复制发给老板，并可视化审核评价与生成核验访问码。

目录根节点还支持可选字段 `merchantContact`（如 `"微信：xxx（备注商家合作）"`），App 底部会自动展示「附近商家合作 / 免费收录」联系入口。

将本机服务放在 HTTPS 反向代理后，向 App 提供统一路径前缀，并在 school.json 中配置完整的 campusGuideUrl。公开服务的限流可在反向代理配置。只有代理会覆盖 X-Real-IP 且本机端口仅代理可访问时，才开启 --trust-loopback-real-ip。SQLite 数据库应和目录文件、media 图片目录分别备份。通过网页后台编辑的店铺会自动原子写入目录文件并热重载，无需重启服务。

默认开放目录和纠错，关闭发布评价。先落实身份核验流程、隐私告知和审核人员，再以 --enable-reviews 开启小范围评价测试。运营人员在线下或经已接入的合规服务完成身份核验后，使用该身份对应的稳定随机引用发放访问码。保持引用私密，使用独立生成的随机值。手机号、姓名、证件号或学号不能作为引用。访问码在手机端只保留于当前校园页面会话，重新进入该会话时可再次输入。重新发码会作废该会员旧码。标准版目前提供人工发码流程。

~~~sh
python3 server/campus_guide.py --database campus-reviews.sqlite3 issue-verified-access <opaque-member-reference>
python3 server/campus_guide.py --database campus-reviews.sqlite3 queue
python3 server/campus_guide.py --database campus-reviews.sqlite3 approve <review-revision-id>
python3 server/campus_guide.py --database campus-reviews.sqlite3 reject <review-revision-id>
python3 server/campus_guide.py --database campus-reviews.sqlite3 approve-nickname <account-id> <requested-nickname>
python3 server/campus_guide.py --database campus-reviews.sqlite3 reject-nickname <account-id> <requested-nickname>
python3 server/campus_guide.py --database campus-reviews.sqlite3 resolve-report <report-id>
~~~

公开评价显示昵称、日期、正文和可选实付。发布和编辑都进入审核。如果旧版数据库中存在仅按安装标识保存的匿名评价，旧表原样保留，供运营方自行留档处置。新客户端读取经过核验和审核的新表。个人注销删除账号和该账号的评价，独立提交的纠错与举报保留供运营处理。

## 安卓送审构建

在 school.json 配置实际可访问的 HTTPS privacyPolicyUrl 和主管部门核发的 appFilingNumber。进入「我的」可打开隐私政策与备案查询。隐私政策按本版本功能填写运营主体、联系方式、数据用途、期限和删除途径。审核涉及评价时，提供审核人员的独立测试账号与审核路径。

按项目现有签名约定使用私有的 keystore.properties 或 ANDROID_KEYSTORE_PATH、ANDROID_KEYSTORE_PASSWORD、ANDROID_KEY_ALIAS、ANDROID_KEY_PASSWORD。应用商店渠道构建使用以下命令。

~~~powershell
.\gradlew.bat :androidApp:assembleStorePackage -PstoreDistribution=true
~~~

构建检查签名文件、隐私政策、备案信息和目录 HTTPS 配置。应用商店渠道合并常用 ABI，移除应用内安装更新的权限和短信接收权限，取件码可继续走通知和剪贴板。发布包关闭启动统计。实际平台申请另需核对主体、类目、截图和版权材料。核对官方的[工信部 App 备案解读](https://www.miit.gov.cn/zwgk/zcjd/art/2023/art_39b4f1acc36745b98478e0ec3e07128d.html)和所选应用商店的规则。

## 本地测试

~~~powershell
python -B -m unittest discover -s server -v
.\gradlew.bat :shared:jvmTest :androidApp:assembleDebug -PguidePreviewUrl=http://10.0.2.2:8091
~~~

10.0.2.2 只用于连接 Android 模拟器宿主上的临时服务。普通测试包构建时省略 guidePreviewUrl，以使用 school.json 的地址。
