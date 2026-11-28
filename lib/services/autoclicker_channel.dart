import 'package:flutter/services.dart';

enum StopMode { indefinitely, fixedTime }

class SavedConfigInfo {
  const SavedConfigInfo({
    required this.name,
    required this.targetCount,
    required this.commonDelayMs,
    required this.stopMode,
    required this.fixedTimeMs,
  });

  final String name;
  final int targetCount;
  final int commonDelayMs;
  final StopMode stopMode;
  final int fixedTimeMs;

  factory SavedConfigInfo.fromMap(Map<dynamic, dynamic> map) {
    return SavedConfigInfo(
      name: (map['name'] as String?) ?? '',
      targetCount: (map['targetCount'] as num?)?.toInt() ?? 0,
      commonDelayMs: (map['commonDelayMs'] as num?)?.toInt() ?? 500,
      stopMode: map['stopMode'] == 'fixedTime'
          ? StopMode.fixedTime
          : StopMode.indefinitely,
      fixedTimeMs: (map['fixedTimeMs'] as num?)?.toInt() ?? 300000,
    );
  }
}

class ClickerStatus {
  const ClickerStatus({
    required this.accessibilityEnabled,
    required this.overlayVisible,
    required this.isRunning,
    required this.commonDelayMs,
    required this.stopMode,
    required this.fixedTimeMs,
    required this.targetSizeDp,
    required this.toolbarSizeDp,
    required this.targetCount,
  });

  final bool accessibilityEnabled;
  final bool overlayVisible;
  final bool isRunning;
  final int commonDelayMs;
  final StopMode stopMode;
  final int fixedTimeMs;
  final int targetSizeDp;
  final int toolbarSizeDp;
  final int targetCount;

  factory ClickerStatus.initial() => const ClickerStatus(
        accessibilityEnabled: false,
        overlayVisible: false,
        isRunning: false,
        commonDelayMs: 500,
        stopMode: StopMode.indefinitely,
        fixedTimeMs: 300000,
        targetSizeDp: 44,
        toolbarSizeDp: 40,
        targetCount: 0,
      );

  factory ClickerStatus.fromMap(Map<dynamic, dynamic> map) {
    return ClickerStatus(
      accessibilityEnabled: map['accessibilityEnabled'] == true,
      overlayVisible: map['overlayVisible'] == true,
      isRunning: map['isRunning'] == true,
      commonDelayMs: (map['commonDelayMs'] as num?)?.toInt() ?? 500,
      stopMode: map['stopMode'] == 'fixedTime'
          ? StopMode.fixedTime
          : StopMode.indefinitely,
      fixedTimeMs: (map['fixedTimeMs'] as num?)?.toInt() ?? 300000,
      targetSizeDp: (map['targetSizeDp'] as num?)?.toInt() ?? 44,
      toolbarSizeDp: (map['toolbarSizeDp'] as num?)?.toInt() ?? 40,
      targetCount: (map['targetCount'] as num?)?.toInt() ?? 0,
    );
  }
}

class AutoClickerChannel {
  static const MethodChannel _channel = MethodChannel('com.loopsr/autoclicker');

  static void listen(void Function(ClickerStatus status) onStatus) {
    _channel.setMethodCallHandler((call) async {
      if (call.method == 'onStateChanged' && call.arguments is Map) {
        onStatus(ClickerStatus.fromMap(call.arguments as Map));
      }
    });
  }

  static Future<ClickerStatus> getStatus() async {
    try {
      final result = await _channel.invokeMethod<Map<dynamic, dynamic>>('getStatus');
      if (result != null) {
        return ClickerStatus.fromMap(result);
      }
    } on MissingPluginException {
      // Running in widget test or non-Android environment.
    }
    return ClickerStatus.initial();
  }

  static Future<void> openAccessibilitySettings() async {
    await _channel.invokeMethod<bool>('openAccessibilitySettings');
  }

  static Future<bool> enableOverlay() async {
    final res = await _channel.invokeMethod<bool>('enableOverlay');
    return res ?? false;
  }

  static Future<void> disableOverlay() async {
    await _channel.invokeMethod<bool>('disableOverlay');
  }

  static Future<void> updateConfig({
    required int commonDelayMs,
    required StopMode stopMode,
    required int fixedTimeMs,
    bool applyToExisting = true,
  }) async {
    await _channel.invokeMethod<bool>('updateConfig', {
      'commonDelayMs': commonDelayMs,
      'stopMode': stopMode == StopMode.fixedTime ? 'fixedTime' : 'indefinitely',
      'fixedTimeMs': fixedTimeMs,
      'applyToExisting': applyToExisting,
    });
  }

  static Future<void> updateAppearance({
    required int targetSizeDp,
    required int toolbarSizeDp,
  }) async {
    await _channel.invokeMethod<bool>('updateAppearance', {
      'targetSizeDp': targetSizeDp,
      'toolbarSizeDp': toolbarSizeDp,
    });
  }

  static Future<List<SavedConfigInfo>> listConfigs() async {
    try {
      final res = await _channel.invokeMethod<List<dynamic>>('listConfigs');
      if (res == null) return const [];
      return res
          .whereType<Map<dynamic, dynamic>>()
          .map(SavedConfigInfo.fromMap)
          .toList();
    } on MissingPluginException {
      return const [];
    }
  }

  static Future<bool> saveCurrentConfig(String name) async {
    final res = await _channel.invokeMethod<bool>('saveCurrentConfig', {'name': name});
    return res ?? false;
  }

  static Future<bool> loadConfig(String name) async {
    final res = await _channel.invokeMethod<bool>('loadConfig', {'name': name});
    return res ?? false;
  }

  static Future<void> deleteConfig(String name) async {
    await _channel.invokeMethod<bool>('deleteConfig', {'name': name});
  }
}
