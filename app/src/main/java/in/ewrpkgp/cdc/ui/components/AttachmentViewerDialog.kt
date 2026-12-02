package `in`.ewrpkgp.cdc.ui.components

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import `in`.ewrpkgp.cdc.data.model.ErpAttachmentKind
import `in`.ewrpkgp.cdc.data.model.ErpAttachmentRequest
import `in`.ewrpkgp.cdc.data.model.PreviewKind
import `in`.ewrpkgp.cdc.data.model.ResolvedErpAttachment
import `in`.ewrpkgp.cdc.ui.theme.CdcBlue
import `in`.ewrpkgp.cdc.ui.theme.CdcTextMuted
import `in`.ewrpkgp.cdc.ui.theme.CdcTextPrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

private const val PDF_CACHE_MAX_KB = 16 * 1024
private const val PDF_RENDER_TARGET_WIDTH = 1200

@Composable
fun AttachmentViewerDialog(
    open: Boolean,
    request: ErpAttachmentRequest?,
    resolved: ResolvedErpAttachment?,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onNotify: (String) -> Unit,
) {
    if (!open) return
    val context = LocalContext.current

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(resolved?.mimeType ?: "application/pdf")
    ) { uri ->
        val data = resolved?.bytes ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(data)
            } ?: error("Cannot open destination file")
            onNotify("Saved ${resolved.filename}")
        }.onFailure { err ->
            onNotify("Save failed: ${err.message ?: "Error"}")
        }
    }

    fun shareResolved(res: ResolvedErpAttachment) {
        runCatching {
            val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
            val safeName = File(res.filename).name.ifBlank {
                "attachment.${res.extension.ifBlank { "bin" }}"
            }
            val file = File(dir, safeName)
            file.writeBytes(res.bytes)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = res.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Open / Share $safeName"))
        }.onFailure { err ->
            onNotify("Share failed: ${err.message ?: "Error"}")
        }
    }

    val kindLabel = when (request?.kind) {
        ErpAttachmentKind.NOTICE -> "Notice Attachment"
        ErpAttachmentKind.JNF -> "Role JD File"
        ErpAttachmentKind.COM -> "Company Brochure"
        ErpAttachmentKind.PPT -> "PPT / Deck"
        ErpAttachmentKind.CV -> "Student CV"
        ErpAttachmentKind.GUID -> "CDC Guidelines"
        null -> "Document"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .systemBarsPadding()
                .padding(horizontal = 8.dp),
        ) {
            Column {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF8FAFC))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(color = Color(0xFFEFF6FF), shape = RoundedCornerShape(4.dp)) {
                                Text(
                                    text = kindLabel.uppercase(Locale.US),
                                    color = CdcBlue,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            if (resolved != null) {
                                Text(
                                    text = ".${resolved.extension.uppercase(Locale.US)} · ${formatSize(resolved.byteLength)}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CdcTextMuted,
                                )
                            }
                        }
                        Text(
                            text = request?.title ?: "Document Preview",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = CdcTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (resolved != null) {
                            IconButton(onClick = { saveLauncher.launch(resolved.filename) }) {
                                Icon(Icons.Default.Download, contentDescription = "Save file", tint = CdcBlue)
                            }
                            IconButton(onClick = { shareResolved(resolved) }) {
                                Icon(Icons.Default.Share, contentDescription = "Share / Open externally", tint = CdcTextPrimary)
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }
                }

                HorizontalDivider()

                // Body
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color(0xFF1E293B)),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        loading -> {
                            Surface(shape = RoundedCornerShape(12.dp), color = Color.White) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(color = CdcBlue)
                                    Text("Fetching official document from ERP…", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text("Streamed directly to your phone — never routed via external servers.", fontSize = 11.sp, color = CdcTextMuted)
                                }
                            }
                        }

                        error != null -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White,
                                modifier = Modifier.padding(20.dp),
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = Color(0xFFDC2626), modifier = Modifier.size(34.dp))
                                    Text("Could not load attachment", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text(error, fontSize = 12.sp, color = CdcTextMuted)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = onRetry,
                                            colors = ButtonDefaults.buttonColors(containerColor = CdcBlue),
                                        ) {
                                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Retry")
                                        }
                                        OutlinedButton(onClick = onDismiss) {
                                            Text("Close")
                                        }
                                    }
                                }
                            }
                        }

                        resolved != null -> {
                            when (resolved.previewKind) {
                                PreviewKind.PDF -> NativePdfPreview(bytes = resolved.bytes)
                                PreviewKind.IMAGE -> NativeImagePreview(bytes = resolved.bytes)
                                PreviewKind.DOWNLOAD -> {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color.White,
                                        modifier = Modifier.padding(20.dp),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(24.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(Icons.Default.TableChart, contentDescription = null, tint = CdcBlue, modifier = Modifier.size(36.dp))
                                            Text(resolved.filename, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                            Text(
                                                ".${resolved.extension.uppercase(Locale.US)} document (${formatSize(resolved.byteLength)}) — ready to save or open.",
                                                fontSize = 12.sp,
                                                color = CdcTextMuted,
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(
                                                    onClick = { saveLauncher.launch(resolved.filename) },
                                                    colors = ButtonDefaults.buttonColors(containerColor = CdcBlue),
                                                ) {
                                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Save")
                                                }
                                                OutlinedButton(onClick = { shareResolved(resolved) }) {
                                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Open / Share")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun clampPanOffsets(
    containerSize: IntSize,
    scale: Float,
    targetX: Float,
    targetY: Float,
): Pair<Float, Float> {
    if (scale <= 1.01f || containerSize.width <= 0 || containerSize.height <= 0) {
        return 0f to 0f
    }
    val maxX = (containerSize.width * (scale - 1f)) / 2f
    val maxY = (containerSize.height * (scale - 1f)) / 2f
    return targetX.coerceIn(-maxX, maxX) to targetY.coerceIn(-maxY, maxY)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NativePdfPreview(bytes: ByteArray) {
    val context = LocalContext.current
    var tempFile by remember(bytes) { mutableStateOf<File?>(null) }
    var pfd by remember(bytes) { mutableStateOf<ParcelFileDescriptor?>(null) }
    var renderer by remember(bytes) { mutableStateOf<PdfRenderer?>(null) }
    val rendererClosed = remember(bytes) { AtomicBoolean(false) }
    var pageCount by remember(bytes) { mutableIntStateOf(0) }
    var renderError by remember(bytes) { mutableStateOf<String?>(null) }

    val bitmapCache = remember(bytes) {
        object : LruCache<Int, Bitmap>(PDF_CACHE_MAX_KB) {
            override fun sizeOf(key: Int, value: Bitmap): Int {
                return (value.byteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    var scale by remember(bytes) { mutableFloatStateOf(1f) }
    var offsetX by remember(bytes) { mutableFloatStateOf(0f) }
    var offsetY by remember(bytes) { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val listState = rememberLazyListState()

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val newScale = (scale * zoomChange).coerceIn(1f, 3f)
        if (newScale <= 1.01f) {
            scale = 1f
            offsetX = 0f
            offsetY = 0f
        } else {
            val (clampedX, clampedY) = clampPanOffsets(
                containerSize = containerSize,
                scale = newScale,
                targetX = offsetX + panChange.x,
                targetY = offsetY + panChange.y,
            )
            scale = newScale
            offsetX = clampedX
            offsetY = clampedY
        }
    }

    DisposableEffect(bytes) {
        val file = runCatching {
            val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
            File.createTempFile("preview_", ".pdf", dir).apply { writeBytes(bytes) }
        }.getOrNull()

        if (file == null) {
            renderError = "Could not open PDF buffer."
        } else {
            runCatching {
                val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val pdfRenderer = PdfRenderer(fd)
                tempFile = file
                pfd = fd
                renderer = pdfRenderer
                pageCount = pdfRenderer.pageCount
            }.onFailure { err ->
                renderError = err.message ?: "Invalid PDF document"
                file.delete()
            }
        }

        onDispose {
            rendererClosed.set(true)
            val currentRenderer = renderer
            if (currentRenderer != null) {
                synchronized(currentRenderer) {
                    runCatching { currentRenderer.close() }
                }
            }
            runCatching { pfd?.close() }
            runCatching { tempFile?.delete() }
            bitmapCache.evictAll()
        }
    }

    if (renderError != null) {
        Text(renderError!!, color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
        return
    }

    val activeRenderer = renderer ?: return
    val currentPage by remember(pageCount) {
        derivedStateOf {
            if (pageCount <= 0) {
                0
            } else {
                val layoutInfo = listState.layoutInfo
                val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                val centeredItem = layoutInfo.visibleItemsInfo.minByOrNull { item ->
                    abs((item.offset + item.size / 2) - viewportCenter)
                }
                ((centeredItem?.index ?: listState.firstVisibleItemIndex) + 1).coerceIn(1, pageCount)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { newSize ->
                containerSize = newSize
                val (clampedX, clampedY) = clampPanOffsets(newSize, scale, offsetX, offsetY)
                offsetX = clampedX
                offsetY = clampedY
            }
            .pointerInput(bytes) {
                detectTapGestures(
                    onDoubleTap = { tapOffset ->
                        if (scale > 1.05f) {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        } else {
                            val targetScale = 2f
                            val rawX = (containerSize.width / 2f - tapOffset.x) * (targetScale - 1f)
                            val rawY = (containerSize.height / 2f - tapOffset.y) * (targetScale - 1f)
                            val (clampedX, clampedY) = clampPanOffsets(containerSize, targetScale, rawX, rawY)
                            scale = targetScale
                            offsetX = clampedX
                            offsetY = clampedY
                        }
                    }
                )
            }
            .transformable(
                state = transformState,
                canPan = { scale > 1.01f },
            ),
    ) {
        LazyColumn(
            state = listState,
            userScrollEnabled = scale <= 1.01f,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offsetX
                    translationY = offsetY
                },
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 52.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(pageCount) { pageIndex ->
                PdfPageCard(
                    renderer = activeRenderer,
                    rendererClosed = rendererClosed,
                    bitmapCache = bitmapCache,
                    pageIndex = pageIndex,
                )
            }
        }

        // Floating page counter + Reset zoom pill
        if (pageCount > 0) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = Color(0xCC0F172A),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, Color(0x33FFFFFF)),
                ) {
                    Text(
                        text = "Page $currentPage / $pageCount",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }

                if (scale > 1.05f) {
                    Surface(
                        onClick = {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        },
                        color = CdcBlue,
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = "Reset zoom",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageCard(
    renderer: PdfRenderer,
    rendererClosed: AtomicBoolean,
    bitmapCache: LruCache<Int, Bitmap>,
    pageIndex: Int,
) {
    var bitmap by remember(renderer, pageIndex) {
        mutableStateOf(bitmapCache.get(pageIndex)?.takeIf { !it.isRecycled })
    }

    LaunchedEffect(renderer, pageIndex) {
        val existing = bitmapCache.get(pageIndex)?.takeIf { !it.isRecycled }
        if (existing != null) {
            bitmap = existing
            return@LaunchedEffect
        }

        val rendered = withContext(Dispatchers.Default) {
            synchronized(renderer) {
                if (rendererClosed.get()) return@withContext null
                bitmapCache.get(pageIndex)?.takeIf { !it.isRecycled }?.let { return@withContext it }

                runCatching {
                    renderer.openPage(pageIndex).use { page ->
                        val targetWidth = PDF_RENDER_TARGET_WIDTH
                        val targetHeight = (targetWidth * page.height.toFloat() / page.width.toFloat())
                            .toInt()
                            .coerceAtLeast(1)
                        // PdfRenderer requires ARGB_8888 as its direct render target; immediately
                        // convert to opaque RGB_565 (half the RAM) and recycle the ARGB buffer.
                        val argb = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                        try {
                            argb.eraseColor(android.graphics.Color.WHITE)
                            page.render(argb, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val rgb565 = argb.copy(Bitmap.Config.RGB_565, false)
                            if (rgb565 != null) {
                                argb.recycle()
                                rgb565
                            } else {
                                argb
                            }
                        } catch (t: Throwable) {
                            argb.recycle()
                            throw t
                        }
                    }
                }.getOrNull()
            }
        }

        if (rendered != null && !rendererClosed.get()) {
            bitmapCache.put(pageIndex, rendered)
            bitmap = rendered
        }
    }

    val bmp = bitmap
    if (bmp == null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.7f)
                .background(Color.White, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = CdcBlue, modifier = Modifier.size(24.dp))
        }
    } else {
        Surface(
            color = Color.White,
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, Color(0xFF334155)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "PDF Page ${pageIndex + 1}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NativeImagePreview(bytes: ByteArray) {
    val bitmap = remember(bytes) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val maxDim = maxOf(opts.outWidth, opts.outHeight)
        var sample = 1
        while (maxDim / sample > 2048) sample *= 2
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    if (bitmap == null) {
        Text("Could not decode image.", color = Color.White, fontSize = 13.sp)
        return
    }

    var scale by remember(bytes) { mutableFloatStateOf(1f) }
    var offsetX by remember(bytes) { mutableFloatStateOf(0f) }
    var offsetY by remember(bytes) { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val newScale = (scale * zoomChange).coerceIn(1f, 3f)
        if (newScale <= 1.01f) {
            scale = 1f
            offsetX = 0f
            offsetY = 0f
        } else {
            val (clampedX, clampedY) = clampPanOffsets(
                containerSize = containerSize,
                scale = newScale,
                targetX = offsetX + panChange.x,
                targetY = offsetY + panChange.y,
            )
            scale = newScale
            offsetX = clampedX
            offsetY = clampedY
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { newSize ->
                containerSize = newSize
                val (clampedX, clampedY) = clampPanOffsets(newSize, scale, offsetX, offsetY)
                offsetX = clampedX
                offsetY = clampedY
            }
            .pointerInput(bytes) {
                detectTapGestures(
                    onDoubleTap = { tapOffset ->
                        if (scale > 1.05f) {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        } else {
                            val targetScale = 2f
                            val rawX = (containerSize.width / 2f - tapOffset.x) * (targetScale - 1f)
                            val rawY = (containerSize.height / 2f - tapOffset.y) * (targetScale - 1f)
                            val (clampedX, clampedY) = clampPanOffsets(containerSize, targetScale, rawX, rawY)
                            scale = targetScale
                            offsetX = clampedX
                            offsetY = clampedY
                        }
                    }
                )
            }
            .transformable(
                state = transformState,
                canPan = { scale > 1.01f },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Attachment preview",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offsetX
                    translationY = offsetY
                },
        )

        if (scale > 1.05f) {
            Surface(
                onClick = {
                    scale = 1f
                    offsetX = 0f
                    offsetY = 0f
                },
                color = CdcBlue,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
            ) {
                Text(
                    text = "Reset zoom",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
    }
}

private fun formatSize(bytes: Int): String {
    if (bytes <= 0) return ""
    if (bytes < 1024) return "$bytes B"
    if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
}
