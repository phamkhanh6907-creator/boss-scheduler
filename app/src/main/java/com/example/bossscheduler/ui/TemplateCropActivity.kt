package com.example.bossscheduler.ui

import android.app.Activity
import android.content.Intent
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.bossscheduler.data.BossRepository
import com.example.bossscheduler.databinding.ActivityTemplateCropBinding

class TemplateCropActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTemplateCropBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTemplateCropBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val imageUriString = intent.getStringExtra(EXTRA_IMAGE_URI)
        val imageUri = imageUriString?.let { Uri.parse(it) }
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

        binding.cropView.setBitmap(bitmap)

        binding.btnCancelCrop.setOnClickListener {
            setResult(Activity.RESULT_CANCELED)
            finish()
        }

        binding.btnSaveCrop.setOnClickListener {
            val cropped = binding.cropView.getCroppedBitmap()
            if (cropped == null) {
                Toast.makeText(this, "Drag a box over the button first.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val repo = BossRepository(this)
            val fileName = repo.saveTemplateBitmap(cropped)
            cropped.recycle()

            setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_TEMPLATE_FILE, fileName))
            finish()
        }
    }

    companion object {
        const val EXTRA_IMAGE_URI = "extra_image_uri"
        const val EXTRA_TEMPLATE_FILE = "extra_template_file"
    }
}
