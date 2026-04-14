package com.translator.wechat.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

open class TranslatorAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d(TAG, "AccessibilityService connected")
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    data class TextNode(
        val text: String,
        val centerX: Int,
        val centerY: Int,
        val rect: Rect,
        val fromDescription: Boolean,
        val packageName: String
    )

    /**
     * Find text nearest to the given screen coordinates.
     * Returns Pair(foundText, debugInfo) — debugInfo helps diagnose issues.
     */
    fun findTextAtPosition(screenX: Int, screenY: Int): Pair<String?, String> {
        val myPkg = packageName
        val textNodes = mutableListOf<TextNode>()
        val descNodes = mutableListOf<TextNode>()
        var windowCount = 0
        var skippedCount = 0

        // === Strategy 1: Iterate all windows via `windows` API ===
        val allWindows = try { windows } catch (_: Exception) { null }

        if (!allWindows.isNullOrEmpty()) {
            for (window in allWindows) {
                val wType = window.type
                // Skip input method and accessibility overlay
                if (wType == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                    skippedCount++
                    continue
                }
                if (wType == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) {
                    skippedCount++
                    continue
                }

                val root = window.root
                if (root == null) {
                    skippedCount++
                    continue
                }

                val pkg = root.packageName?.toString() ?: ""
                // Skip our own app windows
                if (pkg == myPkg || shouldSkipPackage(pkg)) {
                    skippedCount++
                    continue
                }

                windowCount++
                collectAllTextNodes(root, pkg, textNodes, descNodes, 0)
            }
        }

        // === Strategy 2: Fallback to rootInActiveWindow if windows gave nothing ===
        if (textNodes.isEmpty() && descNodes.isEmpty()) {
            val root = rootInActiveWindow
            if (root != null) {
                val pkg = root.packageName?.toString() ?: ""
                if (pkg != myPkg && !shouldSkipPackage(pkg)) {
                    windowCount++
                    collectAllTextNodes(root, pkg, textNodes, descNodes, 0)
                }
            }
        }

        val debugInfo = "窗口:${windowCount} 跳过:${skippedCount} 文本:${textNodes.size} 描述:${descNodes.size}"
        Log.d(TAG, "Search at ($screenX,$screenY) → $debugInfo")

        val allTextNodes = if (textNodes.isNotEmpty()) textNodes else descNodes

        if (allTextNodes.isEmpty()) {
            return Pair(null, debugInfo)
        }

        // First prefer nodes whose bounds directly contain the drop point
        for (node in allTextNodes) {
            if (node.rect.contains(screenX, screenY)) {
                Log.d(TAG, "Direct hit: '${node.text}' fromDescription=${node.fromDescription} pkg=${node.packageName}")
                return Pair(node.text, debugInfo)
            }
        }

        // Otherwise choose the nearest node center
        var bestNode: TextNode? = null
        var bestDist = Int.MAX_VALUE

        for (node in allTextNodes) {
            val dist = Math.abs(node.centerX - screenX) + Math.abs(node.centerY - screenY)
            if (dist < bestDist) {
                bestDist = dist
                bestNode = node
            }
        }

        if (bestNode != null) {
            Log.d(TAG, "Nearest (dist=$bestDist): '${bestNode.text}' fromDescription=${bestNode.fromDescription} pkg=${bestNode.packageName}")
            return Pair(bestNode.text, debugInfo)
        }

        return Pair(null, debugInfo)
    }

    private fun collectAllTextNodes(
        node: AccessibilityNodeInfo,
        packageName: String,
        textNodes: MutableList<TextNode>,
        descNodes: MutableList<TextNode>,
        depth: Int
    ) {
        if (depth > MAX_DEPTH) return

        val rect = Rect()
        node.getBoundsInScreen(rect)

        val text = node.text?.toString()?.trim()
        val desc = node.contentDescription?.toString()?.trim()

        if (!text.isNullOrBlank() && isUsableText(text, rect)) {
            textNodes.add(
                TextNode(
                    text = text,
                    centerX = rect.centerX(),
                    centerY = rect.centerY(),
                    rect = Rect(rect),
                    fromDescription = false,
                    packageName = packageName
                )
            )
        } else if (!desc.isNullOrBlank() && isUsableDescription(desc, rect, packageName)) {
            descNodes.add(
                TextNode(
                    text = desc,
                    centerX = rect.centerX(),
                    centerY = rect.centerY(),
                    rect = Rect(rect),
                    fromDescription = true,
                    packageName = packageName
                )
            )
        }

        // Recurse into children
        for (i in 0 until node.childCount) {
            val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
            collectAllTextNodes(child, packageName, textNodes, descNodes, depth + 1)
        }
    }

    private fun shouldSkipPackage(pkg: String): Boolean {
        if (pkg.isBlank()) return false
        return pkg.contains("systemui", ignoreCase = true) ||
            pkg.contains("cocktailbar", ignoreCase = true) ||
            pkg.contains("edge", ignoreCase = true) ||
            pkg.contains("sidebar", ignoreCase = true) ||
            pkg.contains("smartcapture", ignoreCase = true)
    }

    private fun isUsableText(text: String, rect: Rect): Boolean {
        if (rect.width() <= 0 || rect.height() <= 0) return false
        return text.isNotBlank()
    }

    private fun isUsableDescription(desc: String, rect: Rect, packageName: String): Boolean {
        if (rect.width() <= 0 || rect.height() <= 0) return false
        if (shouldSkipPackage(packageName)) return false
        if (rect.width() < 80 && rect.height() > 200) return false
        if (desc.contains("侧屏", ignoreCase = true)) return false
        if (desc.contains("侧边", ignoreCase = true)) return false
        if (desc.contains("面板", ignoreCase = true)) return false
        if (desc.contains("handle", ignoreCase = true)) return false
        return true
    }

    fun getAllVisibleText(): List<String> {
        val myPkg = packageName
        val textNodes = mutableListOf<TextNode>()
        val descNodes = mutableListOf<TextNode>()

        val allWindows = try { windows } catch (_: Exception) { null }
        if (!allWindows.isNullOrEmpty()) {
            for (window in allWindows) {
                val wType = window.type
                if (wType == AccessibilityWindowInfo.TYPE_INPUT_METHOD ||
                    wType == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue
                val root = window.root ?: continue
                val pkg = root.packageName?.toString() ?: ""
                if (pkg == myPkg || shouldSkipPackage(pkg)) continue
                collectAllTextNodes(root, pkg, textNodes, descNodes, 0)
            }
        }

        if (textNodes.isEmpty() && descNodes.isEmpty()) {
            val root = rootInActiveWindow
            if (root != null) {
                val pkg = root.packageName?.toString() ?: ""
                if (pkg != myPkg && !shouldSkipPackage(pkg)) {
                    collectAllTextNodes(root, pkg, textNodes, descNodes, 0)
                }
            }
        }

        val source = if (textNodes.isNotEmpty()) textNodes else descNodes
        return source
            .map { it.text }
            .filter { it.length >= 2 }
            .distinct()
    }

    companion object {
        private const val TAG = "TranslatorA11y"
        private const val MAX_DEPTH = 30

        var instance: TranslatorAccessibilityService? = null
            private set

        val isEnabled: Boolean
            get() = instance != null
    }
}
