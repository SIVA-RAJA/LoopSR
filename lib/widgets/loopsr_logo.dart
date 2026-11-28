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
      ..strokeWidth = (s * 0.05).clamp(1.5, 4.5);

    final frameRect = RRect.fromRectAndRadius(
      Rect.fromCenter(center: center, width: s * 0.86, height: s * 0.86),
      Radius.circular(s * 0.24),
    );
    canvas.drawRRect(frameRect, framePaint);

    // Inner circular loop arc (exact 260-degree clockwise sweep)
    final strokeW = (s * 0.068).clamp(2.0, 6.5);
    final arcPaint = Paint()
      ..color = Colors.white
      ..style = PaintingStyle.stroke
      ..strokeCap = StrokeCap.round
      ..strokeWidth = strokeW;

    const startAngle = -math.pi * 0.72;
    const sweepAngle = math.pi * 1.48;
    const endAngle = startAngle + sweepAngle;
    final arcRadius = s * 0.24;

    canvas.drawArc(
      Rect.fromCircle(center: center, radius: arcRadius),
      startAngle,
      sweepAngle,
      false,
      arcPaint,
    );

    // Exact tangent-aligned filled triangular arrowhead at endAngle
    final tip = Offset(
      center.dx + arcRadius * math.cos(endAngle),
      center.dy + arcRadius * math.sin(endAngle),
    );
    // Tangent direction for clockwise sweep
    final tangent = endAngle + math.pi / 2;
    final headLen = s * 0.135;
    final headHalfWidth = s * 0.075;

    final forward = Offset(math.cos(tangent), math.sin(tangent));
    final normal = Offset(-math.sin(tangent), math.cos(tangent));

    final tipPoint = tip + forward * (headLen * 0.45);
    final baseCenter = tip - forward * (headLen * 0.55);
    final leftWing = baseCenter + normal * headHalfWidth;
    final rightWing = baseCenter - normal * headHalfWidth;

    final arrowPath = Path()
      ..moveTo(tipPoint.dx, tipPoint.dy)
      ..lineTo(leftWing.dx, leftWing.dy)
      ..lineTo(rightWing.dx, rightWing.dy)
      ..close();

    final fillPaint = Paint()
      ..color = Colors.white
      ..style = PaintingStyle.fill;
    canvas.drawPath(arrowPath, fillPaint);

    // Center tap dot
    canvas.drawCircle(center, s * 0.065, fillPaint);
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
