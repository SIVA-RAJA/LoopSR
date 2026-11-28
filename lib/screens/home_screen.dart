import 'package:flutter/material.dart';
import '../services/autoclicker_channel.dart';
import '../widgets/loopsr_logo.dart';

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> with WidgetsBindingObserver {
  ClickerStatus _status = ClickerStatus.initial();

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    AutoClickerChannel.listen((status) {
      if (mounted) {
        setState(() => _status = status);
      }
    });
    _refreshStatus();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _refreshStatus();
    }
  }

  Future<void> _refreshStatus() async {
    final status = await AutoClickerChannel.getStatus();
    if (mounted) {
      setState(() => _status = status);
    }
  }

  Future<void> _toggleOverlay() async {
    if (_status.overlayVisible) {
      await AutoClickerChannel.disableOverlay();
      await _refreshStatus();
      return;
    }

    if (!_status.accessibilityEnabled) {
      if (!mounted) return;
      await showDialog<void>(
        context: context,
        builder: (ctx) => AlertDialog(
          backgroundColor: const Color(0xFF0E0E0E),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(14),
            side: const BorderSide(color: Colors.white30),
          ),
          title: const Text(
            'Enable Accessibility',
            style: TextStyle(color: Colors.white, fontWeight: FontWeight.w600),
          ),
          content: const Text(
            'LoopSR needs Accessibility Service enabled to show the floating control bar and dispatch taps/swipes.\n\nNo internet or extra permissions are used.',
            style: TextStyle(color: Colors.white70, height: 1.4),
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.of(ctx).pop(),
              child: const Text('CANCEL', style: TextStyle(color: Colors.white60)),
            ),
            TextButton(
              onPressed: () {
                Navigator.of(ctx).pop();
                AutoClickerChannel.openAccessibilitySettings();
              },
              child: const Text('OPEN SETTINGS', style: TextStyle(color: Colors.white)),
            ),
          ],
        ),
      );
      return;
    }

    await AutoClickerChannel.enableOverlay();
    await _refreshStatus();
  }

  Future<void> _openLoopSettingsDialog() async {
    final delayController = TextEditingController(
      text: _status.commonDelayMs.toString(),
    );
    final fixedSecController = TextEditingController(
      text: (_status.fixedTimeMs ~/ 1000).toString(),
    );
    var stopMode = _status.stopMode;
    var useSeconds = false;
    var applyToExisting = true;

    await showDialog<void>(
      context: context,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setDialogState) => AlertDialog(
          backgroundColor: const Color(0xFF0E0E0E),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(14),
            side: const BorderSide(color: Colors.white30),
          ),
          title: const Text(
            'Multi-Target Settings',
            style: TextStyle(color: Colors.white, fontWeight: FontWeight.w600),
          ),
          content: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text(
                  'Common Delay',
                  style: TextStyle(color: Colors.white70, fontSize: 13),
                ),
                const SizedBox(height: 8),
                Row(
                  children: [
                    Expanded(
                      child: TextField(
                        controller: delayController,
                        keyboardType: TextInputType.number,
                        style: const TextStyle(color: Colors.white),
                        decoration: _inputDecoration(),
                      ),
                    ),
                    const SizedBox(width: 8),
                    OutlinedButton(
                      onPressed: () {
                        setDialogState(() {
                          final val = int.tryParse(delayController.text) ?? 500;
                          if (!useSeconds) {
                            delayController.text = (val / 1000).round().clamp(1, 3600).toString();
                          } else {
                            delayController.text = (val * 1000).toString();
                          }
                          useSeconds = !useSeconds;
                        });
                      },
                      style: OutlinedButton.styleFrom(
                        foregroundColor: Colors.white,
                        side: const BorderSide(color: Colors.white30),
                      ),
                      child: Text(useSeconds ? 's' : 'ms'),
                    ),
                  ],
                ),
                const SizedBox(height: 8),
                CheckboxListTile(
                  value: applyToExisting,
                  onChanged: (v) => setDialogState(() => applyToExisting = v ?? true),
                  contentPadding: EdgeInsets.zero,
                  activeColor: Colors.white,
                  checkColor: Colors.black,
                  title: const Text(
                    'Apply delay to all targets',
                    style: TextStyle(color: Colors.white, fontSize: 13),
                  ),
                ),
                const Divider(color: Colors.white24),
                const Text(
                  'Stop After',
                  style: TextStyle(color: Colors.white70, fontSize: 13),
                ),
                RadioGroup<StopMode>(
                  groupValue: stopMode,
                  onChanged: (v) {
                    if (v != null) setDialogState(() => stopMode = v);
                  },
                  child: Column(
                    children: [
                      RadioListTile<StopMode>(
                        value: StopMode.indefinitely,
                        contentPadding: EdgeInsets.zero,
                        activeColor: Colors.white,
                        title: const Text(
                          'Run indefinitely',
                          style: TextStyle(color: Colors.white, fontSize: 14),
                        ),
                      ),
                      RadioListTile<StopMode>(
                        value: StopMode.fixedTime,
                        contentPadding: EdgeInsets.zero,
                        activeColor: Colors.white,
                        title: const Text(
                          'Fixed time (seconds)',
                          style: TextStyle(color: Colors.white, fontSize: 14),
                        ),
                      ),
                    ],
                  ),
                ),
                if (stopMode == StopMode.fixedTime)
                  TextField(
                    controller: fixedSecController,
                    keyboardType: TextInputType.number,
                    style: const TextStyle(color: Colors.white),
                    decoration: _inputDecoration(hint: 'Seconds (e.g. 300)'),
                  ),
              ],
            ),
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.of(ctx).pop(),
              child: const Text('CANCEL', style: TextStyle(color: Colors.white60)),
            ),
            TextButton(
              onPressed: () async {
                final rawDelay = int.tryParse(delayController.text) ?? 500;
                final delayMs = (useSeconds ? rawDelay * 1000 : rawDelay).clamp(50, 3600000);
                final fixedSec = (int.tryParse(fixedSecController.text) ?? 300).clamp(1, 86400);
                await AutoClickerChannel.updateConfig(
                  commonDelayMs: delayMs,
                  stopMode: stopMode,
                  fixedTimeMs: fixedSec * 1000,
                  applyToExisting: applyToExisting,
                );
                if (ctx.mounted) Navigator.of(ctx).pop();
                await _refreshStatus();
              },
              child: const Text('SAVE', style: TextStyle(color: Colors.white)),
            ),
          ],
        ),
      ),
    );
  }

  Future<void> _openManageConfigsDialog() async {
    var configs = await AutoClickerChannel.listConfigs();
    if (!mounted) return;

    await showDialog<void>(
      context: context,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setDialogState) => AlertDialog(
          backgroundColor: const Color(0xFF0E0E0E),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(14),
            side: const BorderSide(color: Colors.white30),
          ),
          title: const Text(
            'Saved Configurations',
            style: TextStyle(color: Colors.white, fontWeight: FontWeight.w600),
          ),
          content: SizedBox(
            width: double.maxFinite,
            child: configs.isEmpty
                ? const Text(
                    'No saved configurations yet.\n\nArrange targets on screen, open the floating toolbar Settings, and tap SAVE CONFIG.',
                    style: TextStyle(color: Colors.white70, fontSize: 13, height: 1.4),
                  )
                : ConstrainedBox(
                    constraints: const BoxConstraints(maxHeight: 280),
                    child: ListView.separated(
                      shrinkWrap: true,
                      itemCount: configs.length,
                      separatorBuilder: (_, _) => const Divider(color: Colors.white12),
                      itemBuilder: (_, index) {
                        final cfg = configs[index];
                        final modeText = cfg.stopMode == StopMode.indefinitely
                            ? 'Loop'
                            : '${cfg.fixedTimeMs ~/ 1000}s';
                        return Row(
                          children: [
                            Expanded(
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(
                                    cfg.name,
                                    style: const TextStyle(
                                      color: Colors.white,
                                      fontWeight: FontWeight.w600,
                                      fontSize: 14,
                                    ),
                                  ),
                                  Text(
                                    '${cfg.targetCount} targets • ${cfg.commonDelayMs}ms • $modeText',
                                    style: const TextStyle(color: Colors.white54, fontSize: 12),
                                  ),
                                ],
                              ),
                            ),
                            TextButton(
                              onPressed: () async {
                                if (!_status.accessibilityEnabled) {
                                  if (ctx.mounted) Navigator.of(ctx).pop();
                                  await _toggleOverlay();
                                  return;
                                }
                                await AutoClickerChannel.loadConfig(cfg.name);
                                if (ctx.mounted) Navigator.of(ctx).pop();
                                await _refreshStatus();
                              },
                              child: const Text('LOAD', style: TextStyle(color: Colors.white)),
                            ),
                            IconButton(
                              icon: const Icon(Icons.delete_outline, color: Colors.white54, size: 20),
                              onPressed: () async {
                                await AutoClickerChannel.deleteConfig(cfg.name);
                                final updated = await AutoClickerChannel.listConfigs();
                                setDialogState(() => configs = updated);
                              },
                            ),
                          ],
                        );
                      },
                    ),
                  ),
          ),
          actions: [
            if (_status.overlayVisible && _status.targetCount > 0)
              TextButton(
                onPressed: () async {
                  final nameCtrl = TextEditingController(
                    text: 'Config ${configs.length + 1}',
                  );
                  final savedName = await showDialog<String>(
                    context: ctx,
                    builder: (saveCtx) => AlertDialog(
                      backgroundColor: const Color(0xFF0E0E0E),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(14),
                        side: const BorderSide(color: Colors.white30),
                      ),
                      title: const Text('Save Current', style: TextStyle(color: Colors.white)),
                      content: TextField(
                        controller: nameCtrl,
                        style: const TextStyle(color: Colors.white),
                        decoration: _inputDecoration(hint: 'Configuration name'),
                      ),
                      actions: [
                        TextButton(
                          onPressed: () => Navigator.of(saveCtx).pop(),
                          child: const Text('CANCEL', style: TextStyle(color: Colors.white60)),
                        ),
                        TextButton(
                          onPressed: () => Navigator.of(saveCtx).pop(nameCtrl.text.trim()),
                          child: const Text('SAVE', style: TextStyle(color: Colors.white)),
                        ),
                      ],
                    ),
                  );
                  if (savedName != null && savedName.isNotEmpty) {
                    await AutoClickerChannel.saveCurrentConfig(savedName);
                    final updated = await AutoClickerChannel.listConfigs();
                    setDialogState(() => configs = updated);
                  }
                },
                child: const Text('SAVE CURRENT', style: TextStyle(color: Colors.white)),
              ),
            TextButton(
              onPressed: () => Navigator.of(ctx).pop(),
              child: const Text('CLOSE', style: TextStyle(color: Colors.white70)),
            ),
          ],
        ),
      ),
    );
  }

  void _openInstructionsDialog() {
    showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        backgroundColor: const Color(0xFF0E0E0E),
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(14),
          side: const BorderSide(color: Colors.white30),
        ),
        title: const Text(
          'How It Works',
          style: TextStyle(color: Colors.white, fontWeight: FontWeight.w600),
        ),
        content: const Text(
          '1. Enable Accessibility Service for LoopSR.\n'
          '2. Tap ENABLE to open the floating toolbar.\n'
          '3. Tap (+) to add numbered tap targets (1, 2, 3...).\n'
          '4. Tap the curved arrow to add a swipe target.\n'
          '5. Tap (-) to remove the last added target.\n'
          '6. Tap any numbered target to set its delay (ms/s) or swipe duration.\n'
          '7. Press Play to loop through targets in order until stopped or fixed time ends.',
          style: TextStyle(color: Colors.white70, height: 1.5, fontSize: 13),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(),
            child: const Text('GOT IT', style: TextStyle(color: Colors.white)),
          ),
        ],
      ),
    );
  }

  InputDecoration _inputDecoration({String? hint}) {
    return InputDecoration(
      hintText: hint,
      hintStyle: const TextStyle(color: Colors.white38),
      filled: true,
      fillColor: const Color(0xFF1A1A1A),
      contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      enabledBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(8),
        borderSide: const BorderSide(color: Colors.white24),
      ),
      focusedBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(8),
        borderSide: const BorderSide(color: Colors.white),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final enabled = _status.accessibilityEnabled;
    final active = _status.overlayVisible;

    return Scaffold(
      backgroundColor: Colors.black,
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 16),
          children: [
            // Header with Logo
            const Row(
              children: [
                LoopSRLogo(size: 46),
                SizedBox(width: 14),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'LoopSR',
                        style: TextStyle(
                          color: Colors.white,
                          fontSize: 22,
                          fontWeight: FontWeight.w700,
                          letterSpacing: 0.6,
                        ),
                      ),
                      Text(
                        'Multi-Target Auto Tapper',
                        style: TextStyle(
                          color: Colors.white60,
                          fontSize: 12,
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
            const SizedBox(height: 20),

            // Accessibility Status Card
            _SectionCard(
              title: 'ACCESSIBILITY SERVICE',
              child: Row(
                children: [
                  Icon(
                    enabled ? Icons.check_circle_outline : Icons.accessibility_new,
                    color: Colors.white,
                    size: 22,
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Text(
                      enabled ? 'Service connected' : 'Tap to enable in Android Settings',
                      style: const TextStyle(color: Colors.white70, fontSize: 13),
                    ),
                  ),
                  if (!enabled)
                    OutlinedButton(
                      onPressed: AutoClickerChannel.openAccessibilitySettings,
                      style: OutlinedButton.styleFrom(
                        foregroundColor: Colors.white,
                        side: const BorderSide(color: Colors.white54),
                      ),
                      child: const Text('ALLOW'),
                    ),
                ],
              ),
            ),
            const SizedBox(height: 16),

            // Multi-Target Mode Card
            _SectionCard(
              title: 'MULTI TARGETS MODE',
              child: Column(
                children: [
                  _ActionRow(
                    icon: Icons.tune,
                    label: 'Loop settings',
                    trailingText: _status.stopMode == StopMode.indefinitely
                        ? '${_status.commonDelayMs}ms • Loop'
                        : '${_status.commonDelayMs}ms • ${_status.fixedTimeMs ~/ 1000}s',
                    onTap: _openLoopSettingsDialog,
                  ),
                  const Divider(color: Colors.white12, height: 1),
                  _ActionRow(
                    icon: Icons.bookmarks_outlined,
                    label: 'Manage configurations',
                    onTap: _openManageConfigsDialog,
                  ),
                  const Divider(color: Colors.white12, height: 1),
                  _ActionRow(
                    icon: Icons.info_outline,
                    label: 'Instructions',
                    onTap: _openInstructionsDialog,
                  ),
                  const SizedBox(height: 16),
                  SizedBox(
                    width: double.infinity,
                    height: 48,
                    child: active
                        ? OutlinedButton(
                            onPressed: _toggleOverlay,
                            style: OutlinedButton.styleFrom(
                              foregroundColor: Colors.white,
                              side: const BorderSide(color: Colors.white, width: 1.5),
                              shape: RoundedRectangleBorder(
                                borderRadius: BorderRadius.circular(10),
                              ),
                            ),
                            child: const Text(
                              'DISABLE',
                              style: TextStyle(
                                fontWeight: FontWeight.w700,
                                letterSpacing: 1.4,
                              ),
                            ),
                          )
                        : ElevatedButton(
                            onPressed: _toggleOverlay,
                            style: ElevatedButton.styleFrom(
                              backgroundColor: Colors.white,
                              foregroundColor: Colors.black,
                              shape: RoundedRectangleBorder(
                                borderRadius: BorderRadius.circular(10),
                              ),
                            ),
                            child: const Text(
                              'ENABLE',
                              style: TextStyle(
                                fontWeight: FontWeight.w700,
                                letterSpacing: 1.4,
                              ),
                            ),
                          ),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 16),

            // Appearance Card
            _SectionCard(
              title: 'OVERLAY SIZE',
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      const Text(
                        'Target size',
                        style: TextStyle(color: Colors.white, fontSize: 14),
                      ),
                      Text(
                        '${_status.targetSizeDp}dp',
                        style: const TextStyle(color: Colors.white60, fontSize: 12),
                      ),
                    ],
                  ),
                  Slider(
                    value: _status.targetSizeDp.toDouble().clamp(32, 64),
                    min: 32,
                    max: 64,
                    divisions: 4,
                    activeColor: Colors.white,
                    inactiveColor: Colors.white24,
                    onChanged: (v) async {
                      final newVal = v.round();
                      await AutoClickerChannel.updateAppearance(
                        targetSizeDp: newVal,
                        toolbarSizeDp: _status.toolbarSizeDp,
                      );
                      await _refreshStatus();
                    },
                  ),
                  const SizedBox(height: 6),
                  Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      const Text(
                        'Control bar size',
                        style: TextStyle(color: Colors.white, fontSize: 14),
                      ),
                      Text(
                        '${_status.toolbarSizeDp}dp',
                        style: const TextStyle(color: Colors.white60, fontSize: 12),
                      ),
                    ],
                  ),
                  Slider(
                    value: _status.toolbarSizeDp.toDouble().clamp(32, 56),
                    min: 32,
                    max: 56,
                    divisions: 3,
                    activeColor: Colors.white,
                    inactiveColor: Colors.white24,
                    onChanged: (v) async {
                      final newVal = v.round();
                      await AutoClickerChannel.updateAppearance(
                        targetSizeDp: _status.targetSizeDp,
                        toolbarSizeDp: newVal,
                      );
                      await _refreshStatus();
                    },
                  ),
                ],
              ),
            ),
            const SizedBox(height: 20),

            const Center(
              child: Text(
                'Auto-stops when disabled, locked, or screen turns off',
                style: TextStyle(color: Colors.white38, fontSize: 11),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _SectionCard extends StatelessWidget {
  const _SectionCard({required this.title, required this.child});

  final String title;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: const Color(0xFF0A0A0A),
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: Colors.white24),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            title,
            style: const TextStyle(
              color: Colors.white60,
              fontSize: 11,
              fontWeight: FontWeight.w600,
              letterSpacing: 1.5,
            ),
          ),
          const SizedBox(height: 12),
          child,
        ],
      ),
    );
  }
}

class _ActionRow extends StatelessWidget {
  const _ActionRow({
    required this.icon,
    required this.label,
    required this.onTap,
    this.trailingText,
  });

  final IconData icon;
  final String label;
  final VoidCallback onTap;
  final String? trailingText;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(8),
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 12),
        child: Row(
          children: [
            Icon(icon, color: Colors.white, size: 20),
            const SizedBox(width: 12),
            Expanded(
              child: Text(
                label,
                style: const TextStyle(color: Colors.white, fontSize: 14),
              ),
            ),
            if (trailingText != null)
              Text(
                trailingText!,
                style: const TextStyle(color: Colors.white54, fontSize: 12),
              ),
            const SizedBox(width: 4),
            const Icon(Icons.chevron_right, color: Colors.white38, size: 18),
          ],
        ),
      ),
    );
  }
}
