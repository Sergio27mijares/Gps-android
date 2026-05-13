package com.emaxd88.phonelocator

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private var hasLocationPermission by mutableStateOf(false)

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        hasLocationPermission = isGranted
        if (!isGranted) {
            Toast.makeText(this, "Permiso de ubicación denegado", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        checkLocationPermission()

        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppNavigation()
                }
            }
        }
    }

    private fun checkLocationPermission() {
        when {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED -> {
                hasLocationPermission = true
            }
            else -> {
                requestPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
    }

    @Composable
    fun AppNavigation() {
        var currentUser by remember { mutableStateOf(auth.currentUser) }

        if (currentUser == null) {
            LoginScreen(
                onLoginSuccess = { currentUser = auth.currentUser }
            )
        } else {
            MainScreen(
                onLogout = {
                    auth.signOut()
                    currentUser = null
                }
            )
        }
    }

    @Composable
    fun LoginScreen(onLoginSuccess: () -> Unit) {
        var email by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        var isLoading by remember { mutableStateOf(false) }
        var errorMessage by remember { mutableStateOf<String?>(null) }

        val context = LocalContext.current

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = "Phone Locator App", style = MaterialTheme.typography.headlineMedium)
            Spacer(modifier = Modifier.height(32.dp))

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Correo Electrónico") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Contraseña") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (errorMessage != null) {
                Text(text = errorMessage!!, color = MaterialTheme.colorScheme.error)
            }

            Spacer(modifier = Modifier.height(24.dp))

            if (isLoading) {
                CircularProgressIndicator()
            } else {
                Button(
                    onClick = {
                        if (email.isNotEmpty() && password.isNotEmpty()) {
                            isLoading = true
                            errorMessage = null
                            auth.signInWithEmailAndPassword(email, password)
                                .addOnCompleteListener(this@MainActivity) { task ->
                                    isLoading = false
                                    if (task.isSuccessful) {
                                        onLoginSuccess()
                                    } else {
                                        errorMessage = "Error al iniciar sesión. Comprueba tus datos."
                                    }
                                }
                        } else {
                            errorMessage = "Por favor ingresa correo y contraseña"
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Iniciar Sesión")
                }

                Spacer(modifier = Modifier.height(16.dp))

                TextButton(onClick = {
                    if (email.isNotEmpty() && password.isNotEmpty()) {
                        isLoading = true
                        errorMessage = null
                        auth.createUserWithEmailAndPassword(email, password)
                            .addOnCompleteListener(this@MainActivity) { task ->
                                isLoading = false
                                if (task.isSuccessful) {
                                    Toast.makeText(context, "Cuenta creada exitosamente", Toast.LENGTH_SHORT).show()
                                    onLoginSuccess()
                                } else {
                                    errorMessage = "Error al registrarse: ${task.exception?.message}"
                                }
                            }
                    } else {
                        errorMessage = "Ingresa un correo y contraseña para registrarte"
                    }
                }) {
                    Text("Crear Cuenta Nueva")
                }
            }
        }
    }

    @Composable
    fun MainScreen(onLogout: () -> Unit) {
        var lastLocation by remember { mutableStateOf<String>("Desconocida") }
        var isUpdating by remember { mutableStateOf(false) }
        var savedLat by remember { mutableStateOf<Double?>(null) }
        var savedLng by remember { mutableStateOf<Double?>(null) }

        val context = LocalContext.current
        val currentUser = auth.currentUser

        LaunchedEffect(Unit) {
            // Load last location from Firestore on startup
            currentUser?.let { user ->
                db.collection("locations").document(user.uid)
                    .get()
                    .addOnSuccessListener { document ->
                        if (document != null && document.exists()) {
                            val lat = document.getDouble("lat")
                            val lng = document.getDouble("lng")
                            val timestamp = document.getLong("timestamp")
                            
                            savedLat = lat
                            savedLng = lng
                            
                            val date = timestamp?.let { Date(it) }
                            val format = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
                            val dateString = if (date != null) format.format(date) else "Desconocida"
                            
                            lastLocation = "Lat: $lat\nLng: $lng\nÚltima act: $dateString"
                        }
                    }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "Mi Ubicación", style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = onLogout) {
                    Text("Cerrar Sesión")
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = "Última Ubicación Guardada:", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = lastLocation)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            if (isUpdating) {
                CircularProgressIndicator()
            } else {
                Button(
                    onClick = {
                        if (hasLocationPermission) {
                            isUpdating = true
                            try {
                                fusedLocationClient.lastLocation
                                    .addOnSuccessListener { location ->
                                        if (location != null) {
                                            val locationData = hashMapOf(
                                                "lat" to location.latitude,
                                                "lng" to location.longitude,
                                                "timestamp" to System.currentTimeMillis()
                                            )
                                            
                                            currentUser?.let { user ->
                                                db.collection("locations").document(user.uid)
                                                    .set(locationData)
                                                    .addOnSuccessListener {
                                                        isUpdating = false
                                                        Toast.makeText(context, "Ubicación guardada en la nube", Toast.LENGTH_SHORT).show()
                                                        
                                                        val format = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
                                                        lastLocation = "Lat: ${location.latitude}\nLng: ${location.longitude}\nÚltima act: ${format.format(Date())}"
                                                        savedLat = location.latitude
                                                        savedLng = location.longitude
                                                    }
                                                    .addOnFailureListener { e ->
                                                        isUpdating = false
                                                        Toast.makeText(context, "Error guardando: ${e.message}", Toast.LENGTH_SHORT).show()
                                                    }
                                            }
                                        } else {
                                            isUpdating = false
                                            Toast.makeText(context, "Ubicación no disponible, asegúrate de tener el GPS encendido", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                            } catch (e: SecurityException) {
                                isUpdating = false
                                Toast.makeText(context, "Error de permisos", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            checkLocationPermission()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Actualizar y Guardar Mi Ubicación")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = {
                    if (savedLat != null && savedLng != null) {
                        val gmmIntentUri = Uri.parse("geo:$savedLat,$savedLng?q=$savedLat,$savedLng(Mi Telefono)")
                        val mapIntent = Intent(Intent.ACTION_VIEW, gmmIntentUri)
                        mapIntent.setPackage("com.google.android.apps.maps")
                        if (mapIntent.resolveActivity(packageManager) != null) {
                            startActivity(mapIntent)
                        } else {
                            // If google maps is not installed, open any maps app
                            val universalMapIntent = Intent(Intent.ACTION_VIEW, gmmIntentUri)
                            startActivity(universalMapIntent)
                        }
                    } else {
                        Toast.makeText(context, "No hay ubicación guardada", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
            ) {
                Text("Abrir en Google Maps")
            }
        }
    }
}
