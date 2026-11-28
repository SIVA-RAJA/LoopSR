import 'dart:math' as math;
import 'package:flutter/material.dart';

class LoopSRLogo extends StatelessWidget {
  const LoopSRLogo({super.key, this.size = 64});

  final double size;

  @override
  Widget build(BuildContext context) {
    return CustomPaint(
      size: Size.square(size),
      painter: _LoopSRLogoPainter(),
    );
  }
}

class _LoopSRLogoPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final s = size.shortestSide;
    final center = Offset(s / 2, s / 2);

    // Outer rounded square frame
    final framePaint = Paint()
      ..color = Colors.white
      ..style = PaintingStyle.stroke
      ..strokeWidth = (s * 0.045).clamp(1.5, 4.0);

    final frameRect = RRect.fromRectAndRadius(
      Rect.fromCenter(center: center, width: s * 0.88, height: s * 0.88),
      Radius.circular(s * 0.24),
    );
    canvas.drawRRect(frameRect, framePaint);

    // Inner loop arc (280 degrees)
    final arcPaint = Paint()
      ..color = Colors.white
      ..style = PaintingStyle.stroke
      ..strokeCap = StrokeCap.round
      ..strokeWidth = (s * 0.065).clamp(2.0, 6.0);

    final arcRadius = s * 0.25;
    canvas.drawArc(
      Rect.fromCircle(center: center, radius: arcRadius),
      -math.pi * 0.65,
      math.pi * 1.55,
      false,
      arcPaint,
    );

    // Arrowhead at the end of the loop arc
    final endAngle = -math.pi * 0.65 + math.pi * 1.55;
    final tip = Offset(
      center.dx + arcRadius * math.cos(endAngle),
      center.dy + arcRadius * math.sin(endAngle),
    );
    final headLen = s * 0.095;
    final arrowPaint = Paint()
      ..color = Colors.white
      ..style = PaintingStyle.stroke
      ..strokeCap = StrokeCap.round
      ..strokeWidth = (s * 0.055).clamp(1.8, 5.0);

    canvas.drawLine(
      tip,
      Offset(
        tip.dx - headLen * math.cos(endAngle - 0.85),
        tip.dy - headLen * math.sin(endAngle - 0.85),
      ),
      arrowPaint,
    );
    canvas.drawLine(
      tip,
      Offset(
        tip.dx - headLen * math.cos(endAngle + 0.55),
        tip.dy - headLen * math.sin(endAngle + 0.55),
      ),
      arrowPaint,
    );

    // Center tap dot
    final dotPaint = Paint()
      ..color = Colors.white
      ..style = PaintingStyle.fill;
    canvas.drawCircle(center, s * 0.07, dotPaint);
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
