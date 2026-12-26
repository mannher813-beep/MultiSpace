package com.techsen.multispace

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import com.techsen.multispace.floating.FloatingDockService

private val Navy = Color(0xFF101827)
private val Blue = Color(0xFF3978F6)
private val Panel = Color(0xFF1B2738)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 20)
        }
        setContent { MultiSpaceHome() }
    }
}

@Composable
private fun MultiSpaceHome() {
    val context = LocalContext.current
    var apps by remember { mutableStateOf(loadLaunchableApps(context)) }
    var query by remember { mutableStateOf("") }
    var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    val filtered = apps.filter { it.label.contains(query, ignoreCase = true) }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Blue,
            background = Navy,
            surface = Panel,
            onBackground = Color.White,
            onSurface = Color.White
        )
    ) {
        Surface(Modifier.fillMaxSize(), color = Navy) {
            Column(Modifier.fillMaxSize().padding(18.dp)) {
                Text("MultiSpace", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Your screen. Your workspace.", color = Color(0xFF9EACC1))
                Spacer(Modifier.height(20.dp))

                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("ESPACE MULTITÂCHE", color = Color(0xFF9EACC1), style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(8.dp))
                        Text("Lance tes applications depuis un panneau flottant.", color = Color.White)
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = {
                                overlayGranted = Settings.canDrawOverlays(context)
                                if (!overlayGranted) {
                                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                                } else {
                                    val service = Intent(context, FloatingDockService::class.java)
                                    ContextCompat.startForegroundService(context, service)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (overlayGranted) "Activer la barre flottante" else "Autoriser l'affichage par-dessus")
                        }
                        Text(
                            if (overlayGranted) "Autorisation de superposition accordée." else "Une autorisation Android est nécessaire.",
                            color = Color(0xFF9EACC1),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                context.stopService(Intent(context, FloatingDockService::class.java))
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Désactiver la barre flottante") }
                    }
                }

                Spacer(Modifier.height(18.dp))
                Text("APPLICATIONS INSTALLÉES", color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Rechercher une application…") }
                )
                Spacer(Modifier.height(8.dp))
                Text("${filtered.size} applications disponibles", color = Color(0xFF9EACC1), style = MaterialTheme.typography.bodySmall)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filtered, key = { it.packageName }) { app ->
                        Row(
                            Modifier.fillMaxWidth()
                                .background(Panel, RoundedCornerShape(14.dp))
                                .clickable { launchApp(context, app.packageName) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                bitmap = app.icon.toBitmap(96, 96).asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier.size(38.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(app.label, Modifier.weight(1f), color = Color.White)
                            Text("OUVRIR", color = Color(0xFF8EB1FF), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}
