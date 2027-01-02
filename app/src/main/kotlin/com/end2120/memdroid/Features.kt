package com.end2120.memdroid

/** 無効にすると常駐が減る標準機能。端末に入っているものだけを画面に出す。 */
data class Feature(val id: String, val title: String, val effect: String, val packages: List<String>)

object Features {
    val all = listOf(
        Feature("bixby", "Bixby", "音声アシスタントと「ハイ、ビクスビー」の待ち受けが使えなくなります。",
            listOf("com.samsung.android.bixby.agent", "com.samsung.android.bixby.wakeup")),
        Feature("bixbyvision", "Bixby Vision", "カメラやギャラリーからの画像検索・翻訳が使えなくなります。",
            listOf("com.samsung.android.visionintelligence", "com.samsung.android.bixbyvision.framework")),
        Feature("aicore", "端末内AI(AICore)", "Gemini Nanoなど、通信せずに端末内で動くAI機能が使えなくなります。",
            listOf("com.google.android.aicore")),
        Feature("edge", "エッジパネル", "画面の端から引き出すパネルが使えなくなります。",
            listOf("com.samsung.android.app.cocktailbarservice", "com.samsung.android.app.taskedge",
                "com.samsung.android.service.peoplestripe")),
        Feature("news", "Samsung News / Free", "ホーム画面の左端に出るニュース画面が使えなくなります。",
            listOf("com.samsung.android.app.spage")),
        Feature("suggest", "スマート提案", "使い方に合わせた提案やスマート提案ウィジェットが表示されなくなります。",
            listOf("com.samsung.android.smartsuggestions")),
        Feature("rubin", "カスタマイズサービス", "使用履歴をもとにしたおすすめや広告の最適化が止まります。",
            listOf("com.samsung.android.rubin.app")),
        Feature("ar", "ARゾーン・AR絵文字", "ARゾーンとAR絵文字が使えなくなります。",
            listOf("com.samsung.android.arzone", "com.samsung.android.aremoji",
                "com.samsung.android.aremojieditor", "com.sec.android.mimage.avatarstickers")),
        Feature("windows", "Windowsにリンク", "PCとの通知・写真・画面の連携が使えなくなります。",
            listOf("com.microsoft.appmanager", "com.samsung.android.mdx")),
        Feature("meta", "Metaの常駐サービス", "FacebookやInstagramの自動更新が止まります。アプリ本体は使えます。",
            listOf("com.facebook.services", "com.facebook.appmanager", "com.facebook.system")),
        Feature("easysetup", "近くの機器の検出", "イヤホンや家電を近づけたときの接続案内が表示されなくなります。",
            listOf("com.samsung.android.easysetup", "com.samsung.android.beaconmanager")),
        Feature("tvplus", "Samsung TV Plus", "Samsung TV Plusが使えなくなります。",
            listOf("com.samsung.android.tvplus")),
        Feature("tips", "Galaxy Tips", "使い方のヒントと、その通知が表示されなくなります。",
            listOf("com.samsung.android.app.tips")),
    )
}
