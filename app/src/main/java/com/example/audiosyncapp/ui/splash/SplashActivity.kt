package com.example.audiosyncapp.ui.splash

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.example.audiosyncapp.MainActivity
import com.example.audiosyncapp.data.api.RetrofitClient
import com.example.audiosyncapp.data.local.TokenManager
import com.example.audiosyncapp.data.repository.AuthRepository
import com.example.audiosyncapp.ui.auth.AuthViewModel
import com.example.audiosyncapp.ui.auth.AuthViewModelFactory
import com.example.audiosyncapp.ui.auth.OtpActivity
import com.radiosync.R

@SuppressLint("CustomSplash")
class SplashActivity : AppCompatActivity() {

    private val viewModel: AuthViewModel by viewModels {
        val tokenManager = TokenManager(this)
        // Correctly use authenticated service to include Bearer token
        val apiService = RetrofitClient.createAuthenticatedService(tokenManager)
        AuthViewModelFactory(AuthRepository(apiService, tokenManager))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        observeSession()
        viewModel.checkSessionAndLoadSources()
    }

    private fun observeSession() {
        viewModel.sessionStatus.observe(this) { status ->
            when (status) {
                is AuthViewModel.SessionStatus.Loading -> {
                    findViewById<ProgressBar>(R.id.progressBar)?.visibility = View.VISIBLE
                }
                is AuthViewModel.SessionStatus.Success -> {
                    startActivity(Intent(this, MainActivity::class.java))
                    finish()
                }
                is AuthViewModel.SessionStatus.Invalid -> {
                    startActivity(Intent(this, OtpActivity::class.java))
                    finish()
                }
                is AuthViewModel.SessionStatus.NetworkUnavailable -> {
                    Toast.makeText(this, "Sin conexión: ${status.message}", Toast.LENGTH_LONG).show()
                    openMainIfSessionOrStreamsElseOtp()
                }
                is AuthViewModel.SessionStatus.Error -> {
                    Toast.makeText(this, "Error: ${status.message}", Toast.LENGTH_LONG).show()
                    openMainIfSessionOrStreamsElseOtp()
                }
            }
        }
    }

    private fun openMainIfSessionOrStreamsElseOtp() {
        val tm = TokenManager(this)
        if (tm.getRefreshToken() != null || tm.getStreams() != null) {
            startActivity(Intent(this, MainActivity::class.java))
        } else {
            startActivity(Intent(this, OtpActivity::class.java))
        }
        finish()
    }
}
