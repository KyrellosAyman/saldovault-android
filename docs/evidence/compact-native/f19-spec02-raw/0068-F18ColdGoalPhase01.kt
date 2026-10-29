package com.saldovault.app

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.Process
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.SavingsPlans
import com.saldovault.core.Currency
import com.saldovault.core.Money
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Source preparation only. Invoke each method separately; the host must prove process-cold custody.
 * Existing VaultTestRunner writes the setup-completed preference outside wallet SQL.
 * Normal VaultApp startup still seeds, recovers staging/voice state, reconciles backup and installs jobs.
 * This test awaits existing startup children, not WorkManager workers, and calls no seed/jobs/settings APIs.
 * SQL guards do not prove all app files/settings unchanged; the host separately compares OS state and
 * the setup-completed preference.
 */
class F18ColdGoalPhase01 {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val arguments get()=InstrumentationRegistry.getArguments()
    private val fingerprint="09d83781d4e1f6adbee8f4099d2ab38f10b44848034a791e75dc1f2a7bb37a4d"
    private val bank="fdd0ff6d-4d00-462b-a0af-48dcfd76a9eb"
    private val fixtureSha="f0712a1be3a9a441a73b9c99e76eda6eb1514fb9fb3a727604aab3688411a02a"
    private val fixtureBase64="ewogICJmaW5nZXJwcmludCI6ICIwOWQ4Mzc4MWQ0ZTFmNmFkYmVlOGY0MDk5ZDJhYjM4ZjEwYjQ0ODQ4MDM0YTc5MWU3NWRjMWYyYTdiYjM3YTRkIiwKICAiZmluYW5jaWFsUm93cyI6ICJbe1widGFibGVcIjpcImFjY291bnRzXCIsXCJjb2x1bW5zXCI6W1wiaWRcIixcIm5hbWVcIixcImN1cnJlbmN5XCIsXCJ0eXBlXCIsXCJhcmNoaXZlZFwiXSxcInJvd3NcIjpbW1wiZXF1aXR5OkVHUFwiLFwiT3BlbmluZyBlcXVpdHlcIixcIkVHUFwiLFwiRVFVSVRZXCIsXCIwXCJdLFtcImVxdWl0eTpFVVJcIixcIk9wZW5pbmcgZXF1aXR5XCIsXCJFVVJcIixcIkVRVUlUWVwiLFwiMFwiXSxbXCJlcXVpdHk6VVNEXCIsXCJPcGVuaW5nIGVxdWl0eVwiLFwiVVNEXCIsXCJFUVVJVFlcIixcIjBcIl0sW1wiZmRkMGZmNmQtNGQwMC00NjJiLWEwYWYtNDhkY2ZkNzZhOWViXCIsXCJDb21wYWN0IGJhbmtcIixcIkVHUFwiLFwiQVNTRVRcIixcIjBcIl0sW1wiZm9vZDpFR1BcIixcIkZvb2QgJiBkaW5pbmdcIixcIkVHUFwiLFwiRVhQRU5TRVwiLFwiMFwiXSxbXCJmb29kOkVVUlwiLFwiRm9vZCAmIGRpbmluZ1wiLFwiRVVSXCIsXCJFWFBFTlNFXCIsXCIwXCJdLFtcImZvb2Q6VVNEXCIsXCJGb29kICYgZGluaW5nXCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiZ3JvY2VyaWVzOkVHUFwiLFwiR3JvY2VyaWVzXCIsXCJFR1BcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiZ3JvY2VyaWVzOkVVUlwiLFwiR3JvY2VyaWVzXCIsXCJFVVJcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiZ3JvY2VyaWVzOlVTRFwiLFwiR3JvY2VyaWVzXCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiaGVhbHRoOkVHUFwiLFwiSGVhbHRoXCIsXCJFR1BcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiaGVhbHRoOkVVUlwiLFwiSGVhbHRoXCIsXCJFVVJcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiaGVhbHRoOlVTRFwiLFwiSGVhbHRoXCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiaG91c2luZzpFR1BcIixcIkhvdXNpbmcgJiBtb3J0Z2FnZVwiLFwiRUdQXCIsXCJFWFBFTlNFXCIsXCIwXCJdLFtcImhvdXNpbmc6RVVSXCIsXCJIb3VzaW5nICYgbW9ydGdhZ2VcIixcIkVVUlwiLFwiRVhQRU5TRVwiLFwiMFwiXSxbXCJob3VzaW5nOlVTRFwiLFwiSG91c2luZyAmIG1vcnRnYWdlXCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiaW5jb21lOkVHUFwiLFwiSW5jb21lXCIsXCJFR1BcIixcIklOQ09NRVwiLFwiMFwiXSxbXCJpbmNvbWU6RVVSXCIsXCJJbmNvbWVcIixcIkVVUlwiLFwiSU5DT01FXCIsXCIwXCJdLFtcImluY29tZTpVU0RcIixcIkluY29tZVwiLFwiVVNEXCIsXCJJTkNPTUVcIixcIjBcIl0sW1wiaW50ZXJlc3Q6RUdQXCIsXCJJbnRlcmVzdCAmIGZlZXNcIixcIkVHUFwiLFwiRVhQRU5TRVwiLFwiMFwiXSxbXCJpbnRlcmVzdDpFVVJcIixcIkludGVyZXN0ICYgZmVlc1wiLFwiRVVSXCIsXCJFWFBFTlNFXCIsXCIwXCJdLFtcImludGVyZXN0OlVTRFwiLFwiSW50ZXJlc3QgJiBmZWVzXCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wic3Vic2NyaXB0aW9uczpFR1BcIixcIlN1YnNjcmlwdGlvbnNcIixcIkVHUFwiLFwiRVhQRU5TRVwiLFwiMFwiXSxbXCJzdWJzY3JpcHRpb25zOkVVUlwiLFwiU3Vic2NyaXB0aW9uc1wiLFwiRVVSXCIsXCJFWFBFTlNFXCIsXCIwXCJdLFtcInN1YnNjcmlwdGlvbnM6VVNEXCIsXCJTdWJzY3JpcHRpb25zXCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wic3lzdGVtOmZ4OkVHUFwiLFwiRlggY2xlYXJpbmdcIixcIkVHUFwiLFwiQ0xFQVJJTkdcIixcIjBcIl0sW1wic3lzdGVtOmZ4OkVVUlwiLFwiRlggY2xlYXJpbmdcIixcIkVVUlwiLFwiQ0xFQVJJTkdcIixcIjBcIl0sW1wic3lzdGVtOmZ4OlVTRFwiLFwiRlggY2xlYXJpbmdcIixcIlVTRFwiLFwiQ0xFQVJJTkdcIixcIjBcIl0sW1widHJhbnNwb3J0OkVHUFwiLFwiVHJhbnNwb3J0XCIsXCJFR1BcIixcIkVYUEVOU0VcIixcIjBcIl0sW1widHJhbnNwb3J0OkVVUlwiLFwiVHJhbnNwb3J0XCIsXCJFVVJcIixcIkVYUEVOU0VcIixcIjBcIl0sW1widHJhbnNwb3J0OlVTRFwiLFwiVHJhbnNwb3J0XCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl0sW1widXRpbGl0aWVzOkVHUFwiLFwiQmlsbHMgJiB1dGlsaXRpZXNcIixcIkVHUFwiLFwiRVhQRU5TRVwiLFwiMFwiXSxbXCJ1dGlsaXRpZXM6RVVSXCIsXCJCaWxscyAmIHV0aWxpdGllc1wiLFwiRVVSXCIsXCJFWFBFTlNFXCIsXCIwXCJdLFtcInV0aWxpdGllczpVU0RcIixcIkJpbGxzICYgdXRpbGl0aWVzXCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl1dfSx7XCJ0YWJsZVwiOlwiZW50cmllc1wiLFwiY29sdW1uc1wiOltcImlkXCIsXCJpZGVtcG90ZW5jeUtleVwiLFwia2luZFwiLFwib2NjdXJyZWRBdFwiLFwibm90ZVwiLFwiZnhJZFwiLFwiZXZpZGVuY2VJZFwiLFwicmV2ZXJzZXNJZFwiXSxcInJvd3NcIjpbW1wiM2ZkYjE4ZDctYzdmYS00OTM2LWEwYTAtMjA2NTBjOTBkMmI3XCIsXCJvcGVuaW5nOmZkZDBmZjZkLTRkMDAtNDYyYi1hMGFmLTQ4ZGNmZDc2YTllYlwiLFwiT1BFTklOR1wiLFwiMTc5MzE0MTA1OTE0NlwiLFwiT3BlbmluZyBiYWxhbmNlXCIsbnVsbCxudWxsLG51bGxdLFtcIjZkNWVhZmMyLTYzNzctNDkxNS04NzM2LWJlMWNkMzM2ODc3OVwiLFwiNmNhYzAxZmUtZmRlMi00MjIxLTg4MjMtMTQ5OWM1MjI1NzhiXCIsXCJFWFBFTlNFXCIsXCIxNzkzMTQxMDYxMjEwXCIsXCJGb29kICYgZGluaW5nXCIsbnVsbCxudWxsLG51bGxdXX0se1widGFibGVcIjpcInBvc3RpbmdzXCIsXCJjb2x1bW5zXCI6W1wiaWRcIixcImVudHJ5SWRcIixcImFjY291bnRJZFwiLFwic2lnbmVkTWlub3JcIixcImN1cnJlbmN5XCIsXCJjYXRlZ29yeUlkXCJdLFwicm93c1wiOltbXCIzZmRiMThkNy1jN2ZhLTQ5MzYtYTBhMC0yMDY1MGM5MGQyYjc6MFwiLFwiM2ZkYjE4ZDctYzdmYS00OTM2LWEwYTAtMjA2NTBjOTBkMmI3XCIsXCJmZGQwZmY2ZC00ZDAwLTQ2MmItYTBhZi00OGRjZmQ3NmE5ZWJcIixcIjEwMDAwXCIsXCJFR1BcIixudWxsXSxbXCIzZmRiMThkNy1jN2ZhLTQ5MzYtYTBhMC0yMDY1MGM5MGQyYjc6MVwiLFwiM2ZkYjE4ZDctYzdmYS00OTM2LWEwYTAtMjA2NTBjOTBkMmI3XCIsXCJlcXVpdHk6RUdQXCIsXCItMTAwMDBcIixcIkVHUFwiLG51bGxdLFtcIjZkNWVhZmMyLTYzNzctNDkxNS04NzM2LWJlMWNkMzM2ODc3OTowXCIsXCI2ZDVlYWZjMi02Mzc3LTQ5MTUtODczNi1iZTFjZDMzNjg3NzlcIixcImZkZDBmZjZkLTRkMDAtNDYyYi1hMGFmLTQ4ZGNmZDc2YTllYlwiLFwiLTEyNTBcIixcIkVHUFwiLG51bGxdLFtcIjZkNWVhZmMyLTYzNzctNDkxNS04NzM2LWJlMWNkMzM2ODc3OToxXCIsXCI2ZDVlYWZjMi02Mzc3LTQ5MTUtODczNi1iZTFjZDMzNjg3NzlcIixcImZvb2Q6RUdQXCIsXCIxMjUwXCIsXCJFR1BcIixcImZvb2Q6RUdQXCJdXX1dIiwKICAiZG9jdW1lbnRzIjogWwogICAgewogICAgICAiaWQiOiAiZGV2aWNlOnJlc3RvcmVFcG9jaCIsCiAgICAgICJraW5kIjogImRldmljZSIsCiAgICAgICJwYXlsb2FkIjogImEyYTZiMDUxLTZlNGQtNDc3MS1hZjNlLTk2NWI3YTgxMTQ0OCIsCiAgICAgICJ1cGRhdGVkQXQiOiAxNzkzMTQxMDUzNzg2CiAgICB9LAogICAgewogICAgICAiaWQiOiAiZm9vZCIsCiAgICAgICJraW5kIjogImNhdGVnb3J5IiwKICAgICAgInBheWxvYWQiOiAie1wiZW5cIjpcIkZvb2QgJiBkaW5pbmdcIixcImFyXCI6XCLYp9mE2LfYudin2YUg2YjYp9mE2YXYt9in2LnZhVwiLFwiaWNvblwiOlwi8J+NvVwiLFwiYWNjZW50XCI6XCIjRDlCNzZBXCIsXCJhbGlhc2VzXCI6W1wiY29mZmVlXCIsXCJkaW5uZXJcIixcImx1bmNoXCIsXCJyZXN0YXVyYW50XCIsXCLZhdi32LnZhVwiLFwi2YLZh9mI2KlcIixcIti62K/Yp9ihXCIsXCLYudi02KfYoVwiXSxcIm5vdGVzXCI6XCJcIixcInJldmlzaW9uXCI6MX0iLAogICAgICAidXBkYXRlZEF0IjogMTc5MzE0MTA1Mzc0MwogICAgfSwKICAgIHsKICAgICAgImlkIjogImdyb2NlcmllcyIsCiAgICAgICJraW5kIjogImNhdGVnb3J5IiwKICAgICAgInBheWxvYWQiOiAie1wiZW5cIjpcIkdyb2Nlcmllc1wiLFwiYXJcIjpcItin2YTYqNmC2KfZhNipXCIsXCJpY29uXCI6XCLwn5uSXCIsXCJhY2NlbnRcIjpcIiM2NkQwQUVcIixcImFsaWFzZXNcIjpbXCJzdXBlcm1hcmtldFwiLFwiZ3JvY2VyaWVzXCIsXCJjYXJyZWZvdXJcIixcItio2YLYp9mE2KlcIixcItiz2YjYqNixINmF2KfYsdmD2KpcIixcItmD2KfYsdmB2YjYsVwiXSxcIm5vdGVzXCI6XCJcIixcInJldmlzaW9uXCI6MX0iLAogICAgICAidXBkYXRlZEF0IjogMTc5MzE0MTA1Mzc0OQogICAgfSwKICAgIHsKICAgICAgImlkIjogImhlYWx0aCIsCiAgICAgICJraW5kIjogImNhdGVnb3J5IiwKICAgICAgInBheWxvYWQiOiAie1wiZW5cIjpcIkhlYWx0aFwiLFwiYXJcIjpcItin2YTYtdit2KlcIixcImljb25cIjpcIuKZpVwiLFwiYWNjZW50XCI6XCIjRTY5QkI1XCIsXCJhbGlhc2VzXCI6W1wicGhhcm1hY3lcIixcImRvY3RvclwiLFwiY2xpbmljXCIsXCLYtdmK2K/ZhNmK2KlcIixcItiv2YPYqtmI2LFcIixcIti52YrYp9iv2KlcIl0sXCJub3Rlc1wiOlwiXCIsXCJyZXZpc2lvblwiOjF9IiwKICAgICAgInVwZGF0ZWRBdCI6IDE3OTMxNDEwNTM3NTkKICAgIH0sCiAgICB7CiAgICAgICJpZCI6ICJob3VzaW5nIiwKICAgICAgImtpbmQiOiAiY2F0ZWdvcnkiLAogICAgICAicGF5bG9hZCI6ICJ7XCJlblwiOlwiSG91c2luZyAmIG1vcnRnYWdlXCIsXCJhclwiOlwi2KfZhNiz2YPZhiDZiNin2YTZgtiz2Lcg2KfZhNi52YLYp9ix2YpcIixcImljb25cIjpcIuKMglwiLFwiYWNjZW50XCI6XCIjRDlCNzZBXCIsXCJhbGlhc2VzXCI6W1wibW9ydGdhZ2VcIixcInJlbnRcIixcItmC2LPYt1wiLFwi2KfZitis2KfYsVwiLFwi2KXZitis2KfYsVwiXSxcIm5vdGVzXCI6XCJcIixcInJldmlzaW9uXCI6MX0iLAogICAgICAidXBkYXRlZEF0IjogMTc5MzE0MTA1Mzc2MwogICAgfSwKICAgIHsKICAgICAgImlkIjogImluc3RydW1lbnQ6ZmRkMGZmNmQtNGQwMC00NjJiLWEwYWYtNDhkY2ZkNzZhOWViIiwKICAgICAgImtpbmQiOiAiaW5zdHJ1bWVudCIsCiAgICAgICJwYXlsb2FkIjogIntcImFjY291bnRcIjpcImZkZDBmZjZkLTRkMDAtNDYyYi1hMGFmLTQ4ZGNmZDc2YTllYlwiLFwibWV0aG9kXCI6XCJERUJJVFwiLFwiYWxpYXNlc1wiOltdfSIsCiAgICAgICJ1cGRhdGVkQXQiOiAxNzkzMTQxMDU5MTQ1CiAgICB9LAogICAgewogICAgICAiaWQiOiAiaW50ZXJlc3QiLAogICAgICAia2luZCI6ICJjYXRlZ29yeSIsCiAgICAgICJwYXlsb2FkIjogIntcImVuXCI6XCJJbnRlcmVzdCAmIGZlZXNcIixcImFyXCI6XCLYp9mE2YHZiNin2KbYryDZiNin2YTYsdiz2YjZhVwiLFwiaWNvblwiOlwiJVwiLFwiYWNjZW50XCI6XCIjRTdBMzZEXCIsXCJhbGlhc2VzXCI6W1wiaW50ZXJlc3RcIixcImZlZVwiLFwi2YHZiNin2KbYr1wiLFwi2LHYs9mI2YVcIl0sXCJub3Rlc1wiOlwiXCIsXCJyZXZpc2lvblwiOjF9IiwKICAgICAgInVwZGF0ZWRBdCI6IDE3OTMxNDEwNTM3NzEKICAgIH0sCiAgICB7CiAgICAgICJpZCI6ICJzZXR0aW5nOmluaXRpYWxpemVkIiwKICAgICAgImtpbmQiOiAic2V0dGluZyIsCiAgICAgICJwYXlsb2FkIjogInRydWUiLAogICAgICAidXBkYXRlZEF0IjogMTc5MzE0MTA1Mzc3MwogICAgfSwKICAgIHsKICAgICAgImlkIjogInNldHRpbmc6bGFuZ3VhZ2UiLAogICAgICAia2luZCI6ICJzZXR0aW5nIiwKICAgICAgInBheWxvYWQiOiAiZW4iLAogICAgICAidXBkYXRlZEF0IjogMTc5MzE0MjM4OTk4MQogICAgfSwKICAgIHsKICAgICAgImlkIjogInNldHRpbmc6cHJpdmFjeVNjcmVlbiIsCiAgICAgICJraW5kIjogInNldHRpbmciLAogICAgICAicGF5bG9hZCI6ICJmYWxzZSIsCiAgICAgICJ1cGRhdGVkQXQiOiAxNzkzMTQxMDUzODIwCiAgICB9LAogICAgewogICAgICAiaWQiOiAic2V0dGluZzp0aGVtZSIsCiAgICAgICJraW5kIjogInNldHRpbmciLAogICAgICAicGF5bG9hZCI6ICJsaWdodCIsCiAgICAgICJ1cGRhdGVkQXQiOiAxNzkzMTQyMDk2MzQ2CiAgICB9LAogICAgewogICAgICAiaWQiOiAic3Vic2NyaXB0aW9ucyIsCiAgICAgICJraW5kIjogImNhdGVnb3J5IiwKICAgICAgInBheWxvYWQiOiAie1wiZW5cIjpcIlN1YnNjcmlwdGlvbnNcIixcImFyXCI6XCLYp9mE2KfYtNiq2LHYp9mD2KfYqlwiLFwiaWNvblwiOlwi4oa7XCIsXCJhY2NlbnRcIjpcIiNCQUExRTRcIixcImFsaWFzZXNcIjpbXCJzdWJzY3JpcHRpb25cIixcIm5ldGZsaXhcIixcItin2LTYqtix2KfZg1wiXSxcIm5vdGVzXCI6XCJcIixcInJldmlzaW9uXCI6MX0iLAogICAgICAidXBkYXRlZEF0IjogMTc5MzE0MTA1Mzc2NgogICAgfSwKICAgIHsKICAgICAgImlkIjogInRyYW5zcG9ydCIsCiAgICAgICJraW5kIjogImNhdGVnb3J5IiwKICAgICAgInBheWxvYWQiOiAie1wiZW5cIjpcIlRyYW5zcG9ydFwiLFwiYXJcIjpcItin2YTZhdmI2KfYtdmE2KfYqlwiLFwiaWNvblwiOlwi8J+al1wiLFwiYWNjZW50XCI6XCIjOERCN0YyXCIsXCJhbGlhc2VzXCI6W1widGF4aVwiLFwidWJlclwiLFwiZnVlbFwiLFwidHJhbnNwb3J0XCIsXCLYqtin2YPYs9mKXCIsXCLYp9mI2KjYsVwiLFwi2KjZhtiy2YrZhlwiLFwi2YXZiNin2LXZhNin2KpcIl0sXCJub3Rlc1wiOlwiXCIsXCJyZXZpc2lvblwiOjF9IiwKICAgICAgInVwZGF0ZWRBdCI6IDE3OTMxNDEwNTM3NTMKICAgIH0sCiAgICB7CiAgICAgICJpZCI6ICJ1dGlsaXRpZXMiLAogICAgICAia2luZCI6ICJjYXRlZ29yeSIsCiAgICAgICJwYXlsb2FkIjogIntcImVuXCI6XCJCaWxscyAmIHV0aWxpdGllc1wiLFwiYXJcIjpcItin2YTZgdmI2KfYqtmK2LEg2YjYp9mE2K7Yr9mF2KfYqlwiLFwiaWNvblwiOlwi4pqhXCIsXCJhY2NlbnRcIjpcIiNFN0EzNkRcIixcImFsaWFzZXNcIjpbXCJlbGVjdHJpY2l0eVwiLFwiaW50ZXJuZXRcIixcIndhdGVyIGJpbGxcIixcItmD2YfYsdio2KfYoVwiLFwi2KfZhtiq2LHZhtiqXCIsXCLYpdmG2KrYsdmG2KpcIixcItmB2KfYqtmI2LHYqVwiXSxcIm5vdGVzXCI6XCJcIixcInJldmlzaW9uXCI6MX0iLAogICAgICAidXBkYXRlZEF0IjogMTc5MzE0MTA1Mzc1NgogICAgfQogIF0KfQ=="

    private fun sha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
    private fun document(row:DocumentRow)=JSONObject().put("id",row.id).put("kind",row.kind).put("payload",row.payload).put("updatedAt",row.updatedAt)
    private fun row(json:JSONObject)=DocumentRow(json.getString("id"),json.getString("kind"),json.getString("payload"),json.getLong("updatedAt"))
    private fun expected():JSONObject {
        val bytes=android.util.Base64.decode(fixtureBase64,android.util.Base64.NO_WRAP)
        check(sha(bytes)==fixtureSha)
        return JSONObject(String(bytes,Charsets.UTF_8))
    }
    private suspend fun startupSettled() {
        // Join only existing application startup children; no activity, ViewModel or test-owned background job.
        withTimeout(20000) { (context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } }
    }
    private fun environment() {
        check(context.packageName=="com.saldovault.app")
        check(Build.VERSION.SDK_INT==36&&"x86_64" in Build.SUPPORTED_ABIS&&Build.HARDWARE=="ranchu")
        check(context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.getSystemService(ConnectivityManager::class.java).activeNetwork==null)
        for(permission in listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS))
            check(context.checkSelfPermission(permission)==PackageManager.PERMISSION_DENIED)
        val voice=File(context.noBackupFilesDir,"voice")
        check(!voice.exists()||voice.walkTopDown().none { it.isFile })
    }
    private fun syncDirectory(directory:File) {
        check(directory.isDirectory&&directory.canonicalFile==directory.absoluteFile)
        val fd=android.system.Os.open(directory.path,android.system.OsConstants.O_RDONLY,0)
        try { android.system.Os.fsync(fd) }finally { android.system.Os.close(fd) }
    }
    private fun mkdir(directory:File) { check(directory.mkdir()) { "Refusing existing directory: $directory" };syncDirectory(checkNotNull(directory.parentFile));syncDirectory(directory) }
    private fun root(stage1:Boolean):File {
        val label=checkNotNull(arguments.getString("evaluationLabel"))
        check(Regex("[a-z0-9-]{1,24}").matches(label))
        val parent=File(context.filesDir.canonicalFile,"qa-f18-cold")
        if(stage1&&!parent.exists())mkdir(parent)
        check(parent.isDirectory&&parent.canonicalFile==parent.absoluteFile)
        val root=File(parent,label)
        if(stage1)mkdir(root)else check(root.isDirectory&&root.canonicalFile==root.absoluteFile)
        return root
    }
    private fun write(file:File,json:JSONObject) {
        val bytes=json.toString(2).toByteArray(Charsets.UTF_8)
        check(file.createNewFile()) { "Refusing evidence overwrite: $file" }
        FileOutputStream(file).use { it.write(bytes);it.fd.sync() }
        check(file.readBytes().contentEquals(bytes));syncDirectory(checkNotNull(file.parentFile))
    }
    private fun selfProcessCheckpoint(priorPid:Int,handoffSha:String):JSONObject {
        fun bytes(path:String)=android.util.Base64.encodeToString(File(path).readBytes(),android.util.Base64.NO_WRAP)
        // Retain the kernel identity before the runner can exit; the host still verifies birth after old-PID absence.
        return JSONObject().put("schema",1).put("stage1Pid",priorPid).put("stage2Pid",Process.myPid()).put("uid",Process.myUid())
            .put("handoffSha256",handoffSha).put("clockTicksPerSecond",android.system.Os.sysconf(android.system.OsConstants._SC_CLK_TCK))
            .put("bootIdBase64",bytes("/proc/sys/kernel/random/boot_id")).put("elapsedRealtimeNanos",android.os.SystemClock.elapsedRealtimeNanos())
            .put("statBase64",bytes("/proc/self/stat")).put("statusBase64",bytes("/proc/self/status")).put("cmdlineBase64",bytes("/proc/self/cmdline"))
    }
    private suspend fun rawWallet():JSONObject=repo.db.withTransaction {
        val financial=JSONArray()
        for(table in listOf("accounts","entries","postings"))repo.db.openHelper.readableDatabase.query("SELECT * FROM $table ORDER BY id").use { cursor->
            val rows=JSONArray()
            while(cursor.moveToNext())rows.put(JSONArray().apply { for(column in 0 until cursor.columnCount)put(if(cursor.isNull(column))JSONObject.NULL else cursor.getString(column)) })
            financial.put(JSONObject().put("table",table).put("columns",JSONArray(cursor.columnNames.toList())).put("rows",rows))
        }
        JSONObject().put("fingerprint",repo.fingerprint()).put("financialRows",financial.toString())
            .put("documents",JSONArray(repo.dao.documents().sortedBy { it.id }.map(::document)))
    }
    private fun exact(expected:JSONObject,actual:JSONObject) {
        check(expected.getString("fingerprint")==actual.getString("fingerprint")) { "Wallet fingerprint differs" }
        check(expected.getString("financialRows")==actual.getString("financialRows")) { "Raw accounts/journals/posting IDs or values differ" }
        check(expected.getJSONArray("documents").toString()==actual.getJSONArray("documents").toString()) { "Exact document values/timestamps differ" }
    }
    private suspend fun originalAdmission(original:JSONObject) {
        exact(expected(),original);check(original.getString("fingerprint")==fingerprint)
        val s=repo.snapshot();check(s.accounts.size==34&&s.entries.size==2&&s.documents.size==14)
        val account=s.accounts.single { it.type in setOf("ASSET","LIABILITY") }
        check(account.id==bank&&account.name=="Compact bank"&&account.currency=="EGP"&&account.type=="ASSET"&&!account.archived)
        check(s.balance(bank)==8750L&&s.docs("goals").isEmpty())
        for(kind in listOf("fx","voice","voicechunk","source","candidate","recurring","occurrence","notice","cursor","entrymeta"))check(s.docs(kind).isEmpty())
        val tables=JSONArray(original.getString("financialRows"));check(tables.getJSONObject(2).getJSONArray("rows").length()==4)
    }
    private fun goal(row:DocumentRow,id:String,name:String) {
        check(UUID.fromString(id).toString()==id&&name=="F18Cold-$id")
        check(row.id==id&&row.kind=="goals"&&row.updatedAt>0)
        val j=JSONObject(row.payload)
        check(j.keys().asSequence().toSet()==setOf("archived","name","target","allocated","currency","account"))
        check(j.get("archived")==false&&j.getString("name")==name&&j.getString("currency")=="EGP"&&j.getString("account")==bank)
        check(j.getLong("target")==5000L&&j.getLong("allocated")==1250L)
    }
    private fun unrelated(original:JSONObject,current:JSONObject,id:String) {
        check(original.getJSONArray("documents").objects().none { it.getString("id")==id })
        check(original.getString("financialRows")==current.getString("financialRows"))
        val docs=current.getJSONArray("documents").objects().filter { it.getString("id")!=id }
        check(original.getJSONArray("documents").toString()==JSONArray(docs).toString()) { "Unowned documents changed; cleanup refused" }
    }
    private suspend fun restoreOwned(original:JSONObject,owned:DocumentRow,name:String) {
        startupSettled();environment()
        repo.db.withTransaction {
            exact(expected(),original);goal(owned,owned.id,name)
            val current=rawWallet();unrelated(original,current,owned.id)
            val actual=repo.dao.document(owned.id)
            if(actual!=null) {
                check(actual==owned) { "Owned row changed; cleanup refused" };goal(actual,owned.id,name)
                repo.dao.deleteDocument(owned.id)
            }
            exact(original,rawWallet());originalAdmission(rawWallet())
        }
    }

    @Test fun stage1SaveOwnedGoalAndHandoff()=runBlocking {
        environment();startupSettled()
        val root=root(true);val folder=File(root,"stage1");mkdir(folder)
        val id=UUID.randomUUID().toString();val name="F18Cold-$id"
        var original:JSONObject?=null;var owned:DocumentRow?=null;var primary:Throwable?=null
        var cleanupFailure:Throwable?=null;var restored=false;var handedOff=false
        try {
            repo.db.withTransaction {
                val before=rawWallet();originalAdmission(before)
                check(repo.dao.document(id)==null);original=before
                write(File(root,"preimage.json"),JSONObject().put("schema",1).put("evaluationLabel",root.name)
                    .put("stage1Pid",Process.myPid()).put("goalId",id).put("goalName",name).put("originalIdAbsent",true)
                    .put("targetMinor",5000).put("allocatedMinor",1250).put("currency","EGP").put("account",bank).put("originalRaw",before.toString()))
                SavingsPlans(repo).goal(id,name,Money(5000,Currency.EGP),1250,bank)
                owned=checkNotNull(repo.dao.document(id));goal(checkNotNull(owned),id,name)
                // A crash after commit still leaves an exact timestamp-bearing ownership checkpoint.
                write(File(folder,"owned-row.json"),JSONObject().put("goal",document(checkNotNull(owned))).put("transactionNotYetCommitted",true))
            }
            startupSettled();environment()
            val after=repo.db.withTransaction {
                val current=rawWallet();unrelated(checkNotNull(original),current,id)
                check(repo.dao.document(id)==owned);check(repo.snapshot().balance(bank)==8750L);current
            }
            write(File(root,"handoff.json"),JSONObject().put("schema",1).put("evaluationLabel",root.name).put("stage1Pid",Process.myPid())
                .put("goalId",id).put("goalName",name).put("originalIdAbsent",true).put("goal",document(checkNotNull(owned)))
                .put("originalRaw",checkNotNull(original).toString()).put("afterRaw",after.toString())
                .put("originalWalletRestored",false).put("intentionalOwnedGoalPresent",true).put("serviceTransactionReturned",true)
                .put("scope","Repository service persistence only; no OS/GUI Save, edit or archive claim"))
            handedOff=true
        }catch(t:Throwable) {
            primary=t
            try { startupSettled();write(File(folder,"failure-wallet.json"),JSONObject().put("rawWallet",rawWallet())) }catch(c:Throwable) { t.addSuppressed(c) }
            if(original!=null&&owned!=null)try { restoreOwned(checkNotNull(original),checkNotNull(owned),name);restored=true }catch(c:Throwable) { cleanupFailure=c;t.addSuppressed(c) }
        }
        val result=JSONObject().put("stage",1).put("stage1Pid",Process.myPid()).put("handedOff",handedOff)
            .put("intentionalOwnedGoalPresent",handedOff).put("originalWalletRestored",restored)
            .put("primaryFailure",primary?.stackTraceToString()?:JSONObject.NULL).put("cleanupFailure",cleanupFailure?.stackTraceToString()?:JSONObject.NULL)
            .put("hostNext","After verified instrumentation inactivity, export and pin handoff.json bytes; verify/stop only the owned app process; invoke stage2 separately. No standard original-wallet reader between stages.")
        try { write(File(folder,"result.json"),result) }catch(t:Throwable) { if(primary!=null)primary.addSuppressed(t)else throw t }
        primary?.let { throw it };Unit
    }

    @Test fun stage2ReopenExactGoalInDifferentPidAndRestoreOriginal()=runBlocking {
        environment();startupSettled()
        val root=root(false);val folder=File(root,"stage2");mkdir(folder)
        var primary:Throwable?=null;var cleanupFailure:Throwable?=null;var original:JSONObject?=null;var owned:DocumentRow?=null
        var name="";var cleanupAllowed=false;var coldReadback=false;var restored=false
        try {
            val expectedSha=checkNotNull(arguments.getString("handoffSha256"));check(Regex("[0-9a-f]{64}").matches(expectedSha))
            val file=File(root,"handoff.json");check(file.isFile&&file.canonicalFile==file.absoluteFile)
            val bytes=file.readBytes();check(sha(bytes)==expectedSha) { "Handoff byte digest differs; no cleanup authorized" }
            val handoff=JSONObject(String(bytes,Charsets.UTF_8))
            check(handoff.getInt("schema")==1&&handoff.getString("evaluationLabel")==root.name)
            check(handoff.getBoolean("originalIdAbsent")&&handoff.getBoolean("serviceTransactionReturned")&&handoff.getBoolean("intentionalOwnedGoalPresent")&&!handoff.getBoolean("originalWalletRestored"))
            val priorPid=handoff.getInt("stage1Pid");check(priorPid>0&&priorPid!=Process.myPid()) { "Same native PID; cold proof and cleanup refused" }
            val id=handoff.getString("goalId");name=handoff.getString("goalName");val saved=row(handoff.getJSONObject("goal"));goal(saved,id,name)
            val before=JSONObject(handoff.getString("originalRaw"));exact(expected(),before)
            check(before.getJSONArray("documents").objects().none { it.getString("id")==id })
            val after=JSONObject(handoff.getString("afterRaw"));unrelated(before,after,id)
            check(after.getJSONArray("documents").objects().map(::row).single { it.id==id }==saved)
            original=before;owned=saved
            startupSettled();environment()
            repo.db.withTransaction {
                val current=rawWallet();exact(after,current)
                check(repo.dao.document(id)==saved);goal(checkNotNull(repo.dao.document(id)),id,name)
                check(repo.snapshot().balance(bank)==8750L)
                cleanupAllowed=true;coldReadback=true
                write(File(folder,"reopened.json"),JSONObject().put("stage1Pid",priorPid).put("stage2Pid",Process.myPid()).put("handoffSha256",expectedSha)
                    .put("rawWallet",current).put("goal",document(saved)).put("nativeDifferentPidReadbackVerified",true).put("hostProcessProofStillRequired",true))
                write(File(folder,"process.json"),selfProcessCheckpoint(priorPid,expectedSha))
            }
        }catch(t:Throwable) {
            primary=t
            try { startupSettled();write(File(folder,"failure-wallet.json"),JSONObject().put("rawWallet",rawWallet())) }catch(c:Throwable) { t.addSuppressed(c) }
        }
        if(cleanupAllowed)try { restoreOwned(checkNotNull(original),checkNotNull(owned),name);restored=true }catch(t:Throwable) { cleanupFailure=t;if(primary!=null)primary.addSuppressed(t)else primary=t }
        // Cleanup truth is independent of a persistence/checkpoint failure; neither is erased by the other.
        val result=JSONObject().put("stage",2).put("stage2Pid",Process.myPid()).put("nativeDifferentPidReadbackVerified",coldReadback)
            .put("cleanupAuthorized",cleanupAllowed).put("originalWalletRestored",restored).put("nativeChecksPassed",primary==null&&coldReadback&&restored)
            .put("hostProcessProofStillRequired",true).put("primaryFailure",primary?.stackTraceToString()?:JSONObject.NULL)
            .put("cleanupFailure",cleanupFailure?.stackTraceToString()?:JSONObject.NULL)
        try { write(File(folder,"result.json"),result) }catch(t:Throwable) { if(primary!=null)primary.addSuppressed(t)else throw t }
        primary?.let { throw it };Unit
    }
}
