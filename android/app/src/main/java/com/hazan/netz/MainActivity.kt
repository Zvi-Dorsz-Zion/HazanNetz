package com.hazan.netz

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.hazan.netz.core.*
import java.util.Locale

/** מסך אחד. האפליקציה היא פעילות אחת עם מחסנית מסכים. */
abstract class Screen(val a: MainActivity) {
    val store get() = a.store
    abstract fun build(): View
    /** נקרא חמש פעמים בשנייה כשהמסך מוצג. */
    open fun tick(now: Long) {}
    /** מחזיר true אם המסך טיפל בחזרה בעצמו. */
    open fun back() = false
    open fun key(code: Int) = false
    /** חץ למעלה או למטה, כשהמסך גולל טקסט. */
    open fun scroll(d: Int) = false
    open val keepOn = false
    open val dim = false
    /** מקום הגלילה, כדי לחזור אליו ממסך פנימי. */
    var scrollY = 0

    fun page(title: String, sub: String? = null, f: LinearLayout.() -> Unit): View = ScrollView(a).apply {
        isFillViewport = true
        addView(a.column(16) {
            add(a.line {
                add(a.text(title, 24f, bold = true).apply { if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true }, w = 0, weight = 1f)
                add(a.button("חזרה") { a.back() }, w = WRAP_CONTENT, start = 8)
            })
            if (sub != null) add(a.text(sub, 15f, C.SOFT), 6)
            f()
        })
    }
}

class MainActivity : Activity() {
    lateinit var store: Store; private set
    private lateinit var root: FrameLayout
    private val stack = ArrayList<Screen>()
    private val handler = Handler(Looper.getMainLooper())
    private val pending = HashMap<Int, (Uri?) -> Unit>()
    private var nextReq = 100
    private var onPermission: ((Boolean) -> Unit)? = null

    /** הממשק תמיד בעברית ומימין לשמאל, גם במכשיר ששפתו אחרת. */
    override fun attachBaseContext(c: Context) {
        val l = Locale("iw", "IL")
        super.attachBaseContext(c)
        // רק השפה והכיוון נקבעים כאן. fontScale = 0 פירושו "כמו במכשיר", וגם הגודל ממשיך להתעדכן בסיבוב
        applyOverrideConfiguration(Configuration().apply { fontScale = 0f; setLocale(l); setLayoutDirection(l) })
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this)
        root = FrameLayout(this).apply { setBackgroundColor(C.NIGHT); layoutDirection = View.LAYOUT_DIRECTION_RTL }
        setContentView(root)
        val live = store.loadLive()
        stack += if (store.profiles.isEmpty()) WelcomeScreen(this) else HomeScreen(this)
        if (live != null) stack += PrayerScreen(this, live)
        show()
    }

    private val ticker = object : Runnable {
        override fun run() {
            stack.lastOrNull()?.let { it.tick(store.now()); flags(it) }
            handler.postDelayed(this, 200)
        }
    }
    override fun onResume() { super.onResume(); handler.removeCallbacks(ticker); handler.post(ticker) }
    override fun onPause() { super.onPause(); handler.removeCallbacks(ticker) }

    private fun flags(s: Screen) {
        val f = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        val on = window.attributes.flags and f != 0
        if (s.keepOn != on) if (s.keepOn) window.addFlags(f) else window.clearFlags(f)
        val want = if (s.dim) when (store.dim) { 1 -> 0.15f; 2 -> 0.02f; else -> -1f } else -1f
        if (window.attributes.screenBrightness != want) window.attributes = window.attributes.apply { screenBrightness = want }
    }

    fun show() {
        val s = stack.last()
        root.removeAllViews(); root.addView(s.build()); s.tick(store.now()); flags(s)
    }
    /** בונה את המסך מחדש ושומר על מקום הגלילה. */
    fun refresh() {
        keepScroll(); show(); toScroll()
    }
    private fun keepScroll() { stack.last().scrollY = (root.getChildAt(0) as? ScrollView)?.scrollY ?: 0 }
    private fun toScroll() { val y = stack.last().scrollY; (root.getChildAt(0) as? ScrollView)?.let { v -> v.post { v.scrollTo(0, y) } } }
    fun open(s: Screen) { keepScroll(); stack += s; show() }
    val top: Screen get() = stack.last()
    fun replace(s: Screen) { stack.removeAt(stack.size - 1); stack += s; show() }
    fun home() { stack.clear(); stack += HomeScreen(this); show() }
    fun back() { if (stack.size > 1) { stack.removeAt(stack.size - 1); hideKeyboard(); show(); toScroll() } else finish() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (!stack.last().back()) back() }

    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); refresh() }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val s = stack.last()
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 && s.key(e.keyCode)) return true
        if (e.action == KeyEvent.ACTION_DOWN && (e.keyCode == KeyEvent.KEYCODE_DPAD_DOWN || e.keyCode == KeyEvent.KEYCODE_DPAD_UP) &&
            s.scroll(if (e.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) 1 else -1)) return true
        // גם את השחרור ואת החזרות של לחצן העוצמה בולעים, אחרת הטלפון ישנה את העוצמה
        if (s is PrayerScreen && store.volumeKeys && (e.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || e.keyCode == KeyEvent.KEYCODE_VOLUME_UP)) return true
        return super.dispatchKeyEvent(e)
    }

    // ---- עזרים
    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    fun showKeyboard(v: View) { (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(v, 0) }
    fun hideKeyboard() {
        (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(root.windowToken, 0)
    }
    fun ask(title: String, msg: String, yes: String, no: String = "ביטול", f: () -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton(yes) { _, _ -> f() }.setNegativeButton(no, null).show()
    }
    fun tell(title: String, msg: String) { AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("סגירה", null).show() }
    fun pick(title: String, items: List<String>, f: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setItems(items.toTypedArray()) { _, i -> f(i) }.show()
    }
    fun pickDate(days: Long, f: (Long) -> Unit) {
        val (y, m, d) = Greg.fromDays(days)
        android.app.DatePickerDialog(this, { _, yy, mm, dd -> f(Greg.toDays(yy, mm + 1, dd)) }, y, m - 1, d).show()
    }
    fun buzz(ms: Long) {
        @Suppress("DEPRECATION") val v = getSystemService(VIBRATOR_SERVICE) as? Vibrator ?: return
        if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        else @Suppress("DEPRECATION") v.vibrate(ms)
    }

    /** @return false אם אין במכשיר אפליקציה שבוחרת קבצים. */
    fun forFile(i: Intent, f: (Uri?) -> Unit): Boolean = try {
        val r = nextReq++; pending[r] = f
        @Suppress("DEPRECATION") startActivityForResult(i, r); true
    } catch (e: ActivityNotFoundException) { false }

    fun openFile(f: (ByteArray, String) -> Unit) {
        val i = Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
        val ok = forFile(i) { u ->
            if (u == null) return@forFile
            try {
                val b = contentResolver.openInputStream(u)!!.use { s ->
                    val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(16384)
                    while (true) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n); require(out.size() < 20_000_000) { "הקובץ גדול מדי" } }
                    out.toByteArray()
                }
                val name = runCatching {
                    contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                }.getOrNull() ?: u.lastPathSegment?.substringAfterLast('/') ?: "קובץ"
                f(b, name)
            } catch (e: Exception) { tell("הקובץ לא נפתח", if (e is IllegalArgumentException) e.message.orEmpty() else "לא הצלחתי לקרוא אותו מהמקום שבו הוא שמור.") }
        }
        if (!ok) toast("אין במכשיר אפליקציה לבחירת קבצים.")
    }

    fun saveFile(name: String, mime: String, data: ByteArray) {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).setType(mime).addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, name)
        val ok = forFile(i) { u ->
            if (u == null) return@forFile
            try { contentResolver.openOutputStream(u)!!.use { it.write(data) }; toast("נשמר: $name") }
            catch (e: Exception) { toast("השמירה נכשלה. ${e.message.orEmpty()}") }
        }
        if (!ok) try {
            // מכשיר בלי בורר קבצים: שומרים בתיקיית האפליקציה
            val f = java.io.File(getExternalFilesDir(null)!!, name); f.writeBytes(data); toast("נשמר בנתיב ${f.path}")
        } catch (e: Exception) { toast("השמירה נכשלה. ${e.message.orEmpty()}") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(r: Int, code: Int, d: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(r, code, d)
        pending.remove(r)?.invoke(if (code == RESULT_OK) d?.data else null)
    }

    fun withLocation(f: (Boolean) -> Unit) {
        val p = android.Manifest.permission.ACCESS_FINE_LOCATION
        if (Build.VERSION.SDK_INT < 23 || checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) { f(true); return }
        onPermission = f; requestPermissions(arrayOf(p, android.Manifest.permission.ACCESS_COARSE_LOCATION), 7)
    }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) {
        super.onRequestPermissionsResult(r, p, g)
        if (r == 7) { onPermission?.invoke(g.any { it == PackageManager.PERMISSION_GRANTED }); onPermission = null }
    }
}
