# Hall Effect

磁気スイッチキーボードの**押し込み具合**で、Minecraftの移動速度や動作を変えるMODです。
Minecraft Java 26.4.1 / Fabric 用（26.3版は `hall-effect` ブランチ）。最初の対応機種は **Pulsar PCMK 3 HE**（TKL / 60）です。

| フォルダ | 内容 |
|---|---|
| `mod/` | MOD本体 |
| `bridge/` | Zalith Launcher用のAndroidアプリ「Hall Effect Bridge」 |
| `common/` | 両方で使う通信部分とテスト |

## できること

* W/A/S/Dを浅く押すとゆっくり、深く押すと速く移動（斜めも滑らか）
* 深く押すとダッシュ、浅く押すとスニーク（スニークは初期設定オフ）
* ボートの速度と曲がり方、クリエイティブ飛行の上昇・下降速度も連動
* デッドゾーン、最大になる深さ、反応曲線、最低速度を「移動・ボート・飛行」ごとに設定
* キーの押し込み具合を画面に表示
* 前進・後退・左右・ジャンプ・スニークを、どのキーでアナログ操作するか選べる（「普通のキー」にも戻せる）
* それ以外のキーもすべて読み取り、普段は普通のキーとして動作

設定はゲーム中に **H** キー、またはMod Menuから開けます。

## 入れ方

### パソコン

1. Fabric Loader、Fabric API と一緒に `hall-effect-*.jar` を `mods` に入れます。
2. PCMK 3 HEをUSBケーブルでつなぎます。ほかのソフトは不要です。

Linuxでは読み取り権限が必要です。`/etc/udev/rules.d/70-hall-effect.rules` に次の1行を書いて、つなぎ直してください。

```
KERNEL=="hidraw*", ATTRS{idVendor}=="3710", TAG+="uaccess"
```

### Android（Zalith Launcher 2）

1. Zalith側の `mods` に jar を入れます。
2. `Hall-Effect-Bridge.apk` をインストールし、キーボードをUSBでつなぎます。
3. rootで使う場合は、KernelSUなどでHall Effect Bridgeを許可します。
4. アプリの「開始」を押し、「キーの確認」でWなどの深さが出ることを確かめます。
5. ゲームを起動すると接続の確認が出るので「許可」を押します（初回だけ）。

| 方式 | 特徴 |
|---|---|
| root | キーボードを普段どおり使いながら読み取る。おすすめ |
| USB | root不要。プレイ中だけアプリがキーボードを預かり、キー操作はMODがゲームに伝える |

## 安全について

* キーボードには**読み取りの命令しか送りません**。設定の変更や保存、ファームウェアには触れません。
* 押し込み量からは入力内容が分かるため、ブリッジは端末内（127.0.0.1）でだけ待ち受け、許可した相手にだけ値を渡します。
* メニューやチャットを開いている間は読み取りを止めます。
* サーバーでは初期設定でオフです。中間の速度がチート対策に引っかかる可能性があるためです。

## 他のMODから使う

`end2120.halleffect.api.HallEffectApi` が公開APIです。キー番号は `InputConstants.KEY_*` と同じです。

```java
if (FabricLoader.getInstance().isModLoaded("hall_effect") && HallEffectApi.isConnected()) {
    float depth = HallEffectApi.depth(InputConstants.KEY_W);            // 0..1、加工なし
    int um      = HallEffectApi.travelMicrometres(InputConstants.KEY_W); // マイクロメートル
    float value = HallEffectApi.value(options.keyUp);                    // デッドゾーンと曲線を適用後
}
```

コンパイル時に依存したくない場合は、FabricのObjectShareから標準の型で受け取れます。

```java
var share = FabricLoader.getInstance().getObjectShare();
if (share.get("hall_effect:depth") instanceof IntToDoubleFunction depth) {
    double w = depth.applyAsDouble(InputConstants.KEY_W);
}
```

| キー | 型 | 内容 |
|---|---|---|
| `hall_effect:depth` | `IntToDoubleFunction` | 0..1 |
| `hall_effect:travel_um` | `IntUnaryOperator` | マイクロメートル |
| `hall_effect:connected` | `BooleanSupplier` | 値が届いているか |

### キーを専用にする

`depth` を読むだけなら、そのキーは普通のキーとしても動き続けます。押し込みに別の意味を持たせるときは、使う間だけ予約してください。

```java
HallEffectApi.claim("modid", InputConstants.KEY_E, InputConstants.KEY_R); // 普通のキーとしての動作が止まる
HallEffectApi.release("modid");                                           // 元に戻る
```

予約中でも、画面（チャットやインベントリ）を開いている間とキーボードが未接続の間は、自動で普通のキーに戻ります。
ObjectShareでは `hall_effect:claim`（`BiConsumer<String, int[]>`、空の配列で解除）です。

メニュー画面でも値が必要なら `HallEffectApi.keepReading("modid", true)` を呼び、終わったら `false` で戻してください。

## ビルドと確認

pushするとGitHub Actionsがビルドし、結果を `hall-effect-26.4-dist` ブランチに置きます。
そのとき実際に26.4.1を起動し、仮想のPCMK 3 HEで歩く速さなどを測ります。

APKは未署名で出力されます。署名鍵はこのリポジトリには置いていません。

PCMK 3 HEはSayoDevice系のファームウェアで動いています。通信方式は、公開されている解析資料をもとに書き直しました。
PulsarおよびSayoDeviceとは関係のない非公式のMODです。
