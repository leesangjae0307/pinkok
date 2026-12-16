package com.frontend

import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.bridge.WritableNativeMap
import com.facebook.react.module.annotations.ReactModule
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * 플레이 스토어에 새 버전이 있는지 묻고, 앱 안에서 업데이트를 시작한다.
 *
 * 플레이로 설치한 앱에서만 동작한다. 개발 중 쓰는 디버그 빌드나 직접 설치한
 * 앱에서는 스토어가 이 앱을 모르기 때문에 "새 버전 없음" 으로 돌려준다.
 * 그래야 개발 중에 쓸데없는 안내가 뜨지 않는다.
 */
@ReactModule(name = AppUpdateModule.NAME)
class AppUpdateModule(reactContext: ReactApplicationContext) :
    ReactContextBaseJavaModule(reactContext) {

  override fun getName(): String = NAME

  /**
   * 새 버전이 있는지 본다.
   *
   * { available: Boolean, versionCode: Int } 를 돌려준다. versionCode 는 스토어에
   * 올라와 있는 쪽의 번호이고, 새 버전이 없으면 0 이다.
   *
   * 물어보다 실패해도 거절하지 않는다. 업데이트 확인은 앱을 쓰는 데 필요한 일이
   * 아니라서, 안 되면 조용히 없는 것으로 친다.
   */
  @ReactMethod
  fun check(promise: Promise) {
    val result = WritableNativeMap()
    try {
      AppUpdateManagerFactory.create(reactApplicationContext)
          .appUpdateInfo
          .addOnSuccessListener { info ->
            val available =
                info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                    info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)
            result.putBoolean("available", available)
            result.putInt("versionCode", if (available) info.availableVersionCode() else 0)
            promise.resolve(result)
          }
          .addOnFailureListener {
            // 플레이로 깔지 않았거나 스토어에 못 닿았다.
            result.putBoolean("available", false)
            result.putInt("versionCode", 0)
            promise.resolve(result)
          }
    } catch (e: Exception) {
      result.putBoolean("available", false)
      result.putInt("versionCode", 0)
      promise.resolve(result)
    }
  }

  /**
   * 업데이트를 시작한다. 플레이가 제 화면을 띄우고 내려받기·설치까지 맡는다.
   *
   * 사용자가 중간에 그만두면 아무 일도 일어나지 않는다. 앱은 그대로 쓰던 자리에
   * 남으므로 따로 처리할 것이 없다.
   */
  @ReactMethod
  fun start(promise: Promise) {
    val activity = currentActivity
    if (activity == null) {
      promise.resolve(false)
      return
    }
    try {
      val manager = AppUpdateManagerFactory.create(reactApplicationContext)
      manager.appUpdateInfo
          .addOnSuccessListener { info ->
            if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
              manager.startUpdateFlowForResult(info, AppUpdateType.IMMEDIATE, activity, REQUEST_CODE)
              promise.resolve(true)
            } else {
              promise.resolve(false)
            }
          }
          .addOnFailureListener { promise.resolve(false) }
    } catch (e: Exception) {
      promise.resolve(false)
    }
  }

  companion object {
    const val NAME = "AppUpdate"
    /** 플레이 업데이트 화면을 띄울 때 쓰는 번호. 결과를 따로 받지는 않는다. */
    private const val REQUEST_CODE = 4321
  }
}
