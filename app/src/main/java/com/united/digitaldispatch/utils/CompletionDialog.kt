
package com.united.digitaldispatch.utils

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.TextView
import com.united.digitaldispatch.R

enum class CompletionStatus {
    SUCCESS,
    ERROR
}

class CompletionDialog(
    private val activity: Activity,
    private val title: String,
    private val message: String,
    private val detail: String? = null,
    private val buttonText: String = "OK",
    private val autoDismissMs: Long = 0L,
    private val status: CompletionStatus = CompletionStatus.SUCCESS,
    private val onDone: () -> Unit = {}
) {

    fun show() {

        if (activity.isFinishing || activity.isDestroyed) return

        val dialog = Dialog(activity)

        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCancelable(false)
        dialog.setContentView(R.layout.dialog_complete)

        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (activity.resources.displayMetrics.widthPixels * 0.92f).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT
            )
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.65f)
        }

        // Views
        val card = dialog.findViewById<View>(R.id.completeCard)

        val check = dialog.findViewById<CompleteCheckView>(
            R.id.completeCheck
        )

        val error = dialog.findViewById<CompleteErrorView>(
            R.id.completeError
        )

        val txtTitle = dialog.findViewById<TextView>(
            R.id.txtCompleteTitle
        )

        val txtMessage = dialog.findViewById<TextView>(
            R.id.txtCompleteMessage
        )

        val txtDetail = dialog.findViewById<TextView>(
            R.id.txtCompleteDetail
        )

        val btn = dialog.findViewById<TextView>(
            R.id.txtCompleteOk
        )

        // Colors based on status
        val accentColor = when (status) {
            CompletionStatus.SUCCESS -> Color.rgb(46, 125, 50)
            CompletionStatus.ERROR -> Color.rgb(211, 47, 47)
        }

        val titleColor = when (status) {
            CompletionStatus.SUCCESS -> Color.rgb(31, 45, 38)
            CompletionStatus.ERROR -> Color.rgb(183, 28, 28)
        }

        // Set content
        txtTitle.text = title
        txtMessage.text = message
        btn.text = buttonText

        txtTitle.setTextColor(titleColor)

        // Select animation
        when (status) {
            CompletionStatus.SUCCESS -> {
                check.visibility = View.VISIBLE
                error.visibility = View.GONE
            }

            CompletionStatus.ERROR -> {
                check.visibility = View.GONE
                error.visibility = View.VISIBLE
            }
        }

        // Optional detail chip
        val hasDetail = !detail.isNullOrBlank()

        if (hasDetail) {
            txtDetail.text = detail
            txtDetail.visibility = View.VISIBLE
            txtDetail.backgroundTintList =
                ColorStateList.valueOf(
                    if (status == CompletionStatus.SUCCESS) {
                        Color.rgb(232, 245, 233)
                    } else {
                        Color.rgb(255, 235, 238)
                    }
                )
            txtDetail.setTextColor(accentColor)
        } else {
            txtDetail.visibility = View.GONE
        }

        // Button color
        btn.backgroundTintList =
            ColorStateList.valueOf(accentColor)

        // Initial animation state
        val slide = 420f

        card.alpha = 0f
        card.translationY = slide

        btn.scaleX = 0.85f
        btn.scaleY = 0.85f

        // Close dialog only once
        var handled = false

        fun close() {
            if (handled) return
            handled = true

            card.animate()
                .translationY(slide * 0.6f)
                .alpha(0f)
                .setDuration(220)
                .setInterpolator(AccelerateInterpolator())
                .withEndAction {
                    if (dialog.isShowing) {
                        dialog.dismiss()
                    }
                    onDone()
                }
                .start()
        }

        btn.setOnClickListener {
            close()
        }

        dialog.show()

        // Step 1: Card slides up
        card.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(430)
            .setInterpolator(OvershootInterpolator(0.9f))
            .start()

        // Step 2: Start the selected icon animation
        card.postDelayed({

            val animationEnd: () -> Unit = {

                val lines = buildList {
                    add(txtTitle)
                    add(txtMessage)
                    if (hasDetail) add(txtDetail)
                }

                var delay = 0L

                // Step 3: Text appears line by line
                lines.forEach { view ->

                    view.translationY = 26f

                    view.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setStartDelay(delay)
                        .setDuration(280)
                        .setInterpolator(DecelerateInterpolator())
                        .start()

                    delay += 100L
                }

                // Step 4: Button appears last
                btn.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setStartDelay(delay + 40)
                    .setDuration(380)
                    .setInterpolator(OvershootInterpolator(2.4f))
                    .start()

                // Optional auto dismiss
                if (autoDismissMs > 0) {
                    btn.postDelayed(
                        { close() },
                        delay + 40 + 380 + autoDismissMs
                    )
                }
            }

            when (status) {
                CompletionStatus.SUCCESS -> {
                    check.start {
                        animationEnd()
                    }
                }

                CompletionStatus.ERROR -> {
                    error.start {
                        animationEnd()
                    }
                }
            }

        }, 200)
    }
}
