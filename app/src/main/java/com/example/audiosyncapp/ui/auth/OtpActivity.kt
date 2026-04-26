package com.example.audiosyncapp.ui.auth

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.util.Patterns
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.example.audiosyncapp.MainActivity
import com.example.audiosyncapp.data.api.RetrofitClient
import com.example.audiosyncapp.data.local.TokenManager
import com.example.audiosyncapp.data.repository.AuthRepository
import com.radiosync.databinding.ActivityOtpBinding

class OtpActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOtpBinding
    private val viewModel: AuthViewModel by viewModels {
        val tokenManager = TokenManager(this)
        val apiService = RetrofitClient.createAuthService()
        AuthViewModelFactory(AuthRepository(apiService, tokenManager))
    }

    private lateinit var deviceId: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOtpBinding.inflate(layoutInflater)
        setContentView(binding.root)

        deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown_device"

        setupListeners()
        setupObservers()
    }

    private fun setupListeners() {
        binding.btnSendEmail.setOnClickListener {
            val email = binding.etEmail.text.toString().trim()
            if (validateEmail(email)) {
                binding.progressBar.visibility = View.VISIBLE
                viewModel.register(email, deviceId)
            }
        }

        binding.btnResendOtp.setOnClickListener {
            val email = binding.etEmail.text.toString().trim()
            viewModel.register(email, deviceId)
        }

        binding.etOtp.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (s?.length == 6) {
                    val email = binding.etEmail.text.toString().trim()
                    binding.progressBar.visibility = View.VISIBLE
                    viewModel.verifyOtp(email, s.toString(), deviceId)
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun setupObservers() {
        viewModel.registerResult.observe(this) { result ->
            binding.progressBar.visibility = View.GONE
            result.onSuccess {
                binding.otpCard.visibility = View.VISIBLE
                Toast.makeText(this, "Código enviado al correo", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(this, "Error: ${it.message}", Toast.LENGTH_LONG).show()
            }
        }

        viewModel.verifyResult.observe(this) { result ->
            binding.progressBar.visibility = View.GONE
            result.onSuccess {
                Toast.makeText(this, "Verificación exitosa", Toast.LENGTH_SHORT).show()
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            }.onFailure {
                Toast.makeText(this, "Error: ${it.message}", Toast.LENGTH_LONG).show()
                binding.etOtp.text?.clear()
            }
        }

        viewModel.resendTimer.observe(this) { time ->
            binding.btnResendOtp.text = if (viewModel.canResend.value == true) {
                "Reenviar código de verificación"
            } else {
                "Reenviar en $time"
            }
        }

        viewModel.canResend.observe(this) { canResend ->
            binding.btnResendOtp.isEnabled = canResend
        }
    }

    private fun validateEmail(email: String): Boolean {
        return if (email.isEmpty()) {
            binding.tilEmail.error = "El email no puede estar vacío"
            false
        } else if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.tilEmail.error = "Introduce un email válido"
            false
        } else {
            binding.tilEmail.error = null
            true
        }
    }
}
