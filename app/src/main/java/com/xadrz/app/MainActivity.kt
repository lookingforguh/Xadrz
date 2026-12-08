package com.xadrz.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.xadrz.app.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.cardAccessibility.setOnClickListener {
            openAccessibilitySettings()
        }

        binding.cardOverlay.setOnClickListener {
            requestOverlayPermission()
        }

        binding.btnStart.setOnClickListener {
            if (!isAccessibilityEnabled()) {
                Toast.makeText(this, "Ative a Acessibilidade primeiro", Toast.LENGTH_SHORT).show()
                openAccessibilitySettings()
                return@setOnClickListener
            }
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Permita o overlay primeiro", Toast.LENGTH_SHORT).show()
                requestOverlayPermission()
                return@setOnClickListener
            }
            startOverlayService()
        }
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    private fun updateStatus() {
        val accessOk = isAccessibilityEnabled()
        binding.tvAccessStatus.text = if (accessOk) "🟢 Ativado" else "🔴 Desativado"
        binding.tvAccessStatus.setTextColor(
            if (accessOk) 0xFF4CAF50.toInt() else 0xFFF44336.toInt()
        )

        val overlayOk = Settings.canDrawOverlays(this)
        binding.tvOverlayStatus.text = if (overlayOk) "🟢 Ativado" else "🔴 Desativado"
        binding.tvOverlayStatus.setTextColor(
            if (overlayOk) 0xFF4CAF50.toInt() else 0xFFF44336.toInt()
        )

        val ready = accessOk && overlayOk
        binding.btnStart.isEnabled = true
        binding.btnStart.text = if (ready) "▶  Iniciar Helper" else "⚙  Configurar Permissões"
    }

    private fun isAccessibilityEnabled(): Boolean {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabled = am.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        )
        return enabled.any {
            it.resolveInfo.serviceInfo.packageName == packageName
        }
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun requestOverlayPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
    }

    private fun startOverlayService() {
        val intent = Intent(this, OverlayService::class.java)
        startForegroundService(intent)
        Toast.makeText(this, "Helper iniciado! Abra o app de xadrez.", Toast.LENGTH_LONG).show()
    }
}
