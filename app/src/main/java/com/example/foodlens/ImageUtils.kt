package com.example.foodlens

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.IOException

object ImageUtils {
    /** 비전 모델 입력에 충분한 최대 변 길이. 이보다 크면 업로드만 느려지고 정확도 이득이 없습니다. */
    private const val MAX_EDGE = 1568

    /** 사진을 읽어 방향을 바로잡고 MAX_EDGE 이하로 줄인 비트맵을 돌려줍니다. */
    fun loadScaledBitmap(resolver: ContentResolver, uri: Uri): Bitmap {
        // 1) 크기만 먼저 읽어 디코딩 배율 결정 (메모리 절약)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2

        // 2) 실제 디코딩
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("이미지를 읽을 수 없습니다.")

        // 3) EXIF 회전 보정 + 최종 축소
        val rotation = resolver.openInputStream(uri).use { stream ->
            if (stream == null) 0 else ExifInterface(stream).rotationDegrees
        }
        val scale = minOf(1f, MAX_EDGE.toFloat() / maxOf(decoded.width, decoded.height))
        if (rotation == 0 && scale == 1f) return decoded
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(rotation.toFloat())
        }
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }

    fun toJpegBytes(bitmap: Bitmap): ByteArray =
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            out.toByteArray()
        }
}
