package com.example.bossscheduler.ui

import android.app.Activity
import android.content.Intent
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.bossscheduler.databinding.ActivityTapPickerBinding

class TapPositionPickerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTapPickerBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTapPickerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val imageUri = intent.getStringExtra(EXTRA_IMAGE_URI)?.let { Uri.parse(it) }
        if (imageUri == null) {
            finish()
            return
        }

        val bitmap = runCatching {
            val source = ImageDecoder.createSource(contentResolver, imageUri)
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.isMutableRequired = false
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull()

        if (bitmap == null) {
            Toast.makeText(this, "Could not load screenshot.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        binding.tapPickerView.setBitmap(bitmap)
        binding.tapPickerView.onPointsChanged = { count ->
            binding.btnSaveTaps.text = "Save $count Taps"
        }

        binding.btnUndoTap.setOnClickListener {
            binding.tapPickerView.undoLast()
        }

        binding.btnSaveTaps.setOnClickListener {
            val pts = binding.tapPickerView.getNormalizedPoints()
            if (pts.isEmpty()) {
                Toast.makeText(this, "Tap at least 1 place on the screen.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val xs = FloatArray(pts.size) { pts[it].x }
            val ys = FloatArray(pts.size) { pts[it].y }
            setResult(
                Activity.RESULT_OK,
                Intent()
                    .putExtra(EXTRA_XS, xs)
                    .putExtra(EXTRA_YS, ys)
            )
            finish()
        }
    }

    companion object {
        const val EXTRA_IMAGE_URI = "extra_image_uri"
        const val EXTRA_XS = "extra_xs"
        const val EXTRA_YS = "extra_ys"
    }
}
