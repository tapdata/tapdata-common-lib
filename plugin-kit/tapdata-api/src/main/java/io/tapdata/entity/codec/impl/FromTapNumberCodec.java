package io.tapdata.entity.codec.impl;

import io.tapdata.entity.annotations.Implementation;
import io.tapdata.entity.codec.FromTapValueCodec;
import io.tapdata.entity.codec.TapDefaultCodecs;
import io.tapdata.entity.schema.type.TapNumber;
import io.tapdata.entity.schema.type.TapFloat;
import io.tapdata.entity.schema.type.TapDouble;
import io.tapdata.entity.schema.type.TapCoefficientFloat;
import io.tapdata.entity.schema.value.TapNumberValue;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

@Implementation(value = FromTapValueCodec.class, type = TapDefaultCodecs.TAP_NUMBER_VALUE, buildNumber = 0)
public class FromTapNumberCodec implements FromTapValueCodec<TapNumberValue> {
    @Override
    public Object fromTapValue(TapNumberValue tapValue) {
        if (tapValue == null || tapValue.getNumberValue() == null)
            return null;
        Number value = tapValue.getNumberValue();
        // Keep historical target conversion for existing Double payloads. Compatible rounding and
        // target validation apply only to the new exact-number API.
        if (value instanceof Double) return fromLegacyDouble(tapValue);
        TapNumber type = tapValue.getTapType();
        if (type == null)
            return value;

        // fixed=false also describes decimal floating types (NUMERIC/DECFLOAT/Oracle FLOAT).
        // Only an explicit declaration or dedicated schema class permits binary conversion.
        boolean floating = Boolean.TRUE.equals(type.getBinaryFloat())
                || type instanceof TapFloat
                || type instanceof TapDouble
                || type instanceof TapCoefficientFloat;
        if (floating) return fromBinaryNumber(value, type);
        if (isUnconstrained(type)) return value;
        // Double payloads have already taken the legacy path.
        if (value instanceof Float && !Float.isFinite(value.floatValue()))
            throw new ArithmeticException("Non-finite number cannot be converted to a constrained decimal or integer");
        BigDecimal decimal = toDecimal(value);
        Integer scale = Boolean.FALSE.equals(type.getScaleDeclared()) ? null : type.getScale();
        // A preferred width is a matching hint too; it cannot force integer narrowing.
        boolean integralWidth = type.getBit() != null && !Boolean.FALSE.equals(type.getFixed())
                && !Boolean.FALSE.equals(type.getBoundsDeclared());
        // Integral mappings may omit scale as well as fixed.
        if (scale == null && integralWidth && (type.getScale() == null || type.getScale() == 0))
            scale = 0;
        // A literal spec scale is a ceiling, not a request to pad every output value.
        // DDL scale and old/manual schemas retain exact scale alignment.
        if (scale == null && type.getScaleUpperLimit() != null)
            scale = Math.min(decimal.scale(), type.getScaleUpperLimit());
        // Decimal mappings also derive min/max from precision. Only a storage width
        // without a floating marker identifies an integer; bounds alone do not.
        boolean integerTarget = scale != null && scale == 0 && integralWidth
                && (type.getScale() == null || type.getScale() == 0);
        // Validate the converted value: rounding can carry into an overflowing digit.
        if (scale != null) decimal = decimal.setScale(scale, integerTarget
                ? RoundingMode.DOWN : RoundingMode.HALF_UP);
        checkBounds(decimal, type, value);
        if (!Boolean.FALSE.equals(type.getPrecisionDeclared()) && type.getPrecision() != null) {
            boolean precisionOnly = !Boolean.TRUE.equals(type.getScaleDeclared())
                    && Boolean.TRUE.equals(type.getPrecisionDeclared());
            // Trailing fractional zeros do not consume capacity. Preserve the output
            // representation and old/manual schemas' significant-digit contract.
            BigDecimal coefficient = precisionOnly ? decimal.stripTrailingZeros() : decimal;
            long digits = coefficient.precision();
            if (precisionOnly && coefficient.signum() != 0)
                digits -= Math.min((long) coefficient.scale(), 0L);
            if (digits > type.getPrecision())
                throw new ArithmeticException("Number exceeds target precision: " + value);
        }
        if (scale == null && !Boolean.TRUE.equals(type.getFixed()))
            return value;
        return integerTarget ? narrowInteger(decimal, type) : decimal;
    }

    private boolean isUnconstrained(TapNumber type) {
        return type.getScale() == null && !Boolean.TRUE.equals(type.getFixed())
                && type.getMinValue() == null && type.getMaxValue() == null
                && type.getPrecision() == null && type.getBit() == null
                && !Boolean.TRUE.equals(type.getUnsigned());
    }

    private Number narrowInteger(BigDecimal decimal, TapNumber type) {
        // An integer width without bounds does not impose an inferred 64-bit limit.
        if (type.getMinValue() == null && type.getMaxValue() == null) {
            BigInteger integer = decimal.toBigIntegerExact();
            return integer.bitLength() <= 63 ? (Number) integer.longValueExact() : integer;
        }
        if (type.getMinValue() != null && type.getMaxValue() != null) {
            BigDecimal min = type.getMinValue();
            BigDecimal max = type.getMaxValue();
            if (min.compareTo(BigDecimal.valueOf(Byte.MIN_VALUE)) >= 0 && max.compareTo(BigDecimal.valueOf(Byte.MAX_VALUE)) <= 0)
                return decimal.byteValueExact();
            if (min.compareTo(BigDecimal.valueOf(Short.MIN_VALUE)) >= 0 && max.compareTo(BigDecimal.valueOf(Short.MAX_VALUE)) <= 0)
                return decimal.shortValueExact();
            if (min.compareTo(BigDecimal.valueOf(Integer.MIN_VALUE)) >= 0 && max.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) <= 0)
                return decimal.intValueExact();
            if (min.compareTo(BigDecimal.valueOf(Long.MIN_VALUE)) >= 0 && max.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) <= 0)
                return decimal.longValueExact();
        }
        return decimal;
    }

    private Number fromBinaryNumber(Number value, TapNumber type) {
        boolean float32 = type instanceof TapFloat
                || (!(type instanceof TapDouble) && Integer.valueOf(32).equals(type.getBit()));
        // Preserve non-finite Float payloads. Finite payloads must not overflow.
        boolean nonFinite = value instanceof Float && !Float.isFinite(value.floatValue());
        // Mapping bounds describe matching, not IEEE capacity. Check unsigned
        // against the original value so negative underflow cannot hide its sign.
        if (float32) {
            float result = value.floatValue();
            if (!nonFinite) {
                if (!Float.isFinite(result)) throw new ArithmeticException("Float overflow: " + value);
                checkFloatingUnsigned(type, value);
            }
            return result;
        }
        double result = value.doubleValue();
        if (!nonFinite) {
            if (!Double.isFinite(result)) throw new ArithmeticException("Double overflow: " + value);
            checkFloatingUnsigned(type, value);
        }
        return result;
    }

    private void checkFloatingUnsigned(TapNumber type, Number value) {
        if (Boolean.TRUE.equals(type.getUnsigned()) && toDecimal(value).signum() < 0)
            throw new ArithmeticException("Negative number for unsigned target: " + value);
    }

    private void checkBounds(BigDecimal decimal, TapNumber type, Number value) {
        if (Boolean.TRUE.equals(type.getUnsigned()) && decimal.signum() < 0)
            throw new ArithmeticException("Negative number for unsigned target: " + value);
        if (!Boolean.FALSE.equals(type.getBoundsDeclared()) &&
                (type.getMinValue() != null && decimal.compareTo(type.getMinValue()) < 0
                || type.getMaxValue() != null && decimal.compareTo(type.getMaxValue()) > 0))
            throw new ArithmeticException("Number outside target bounds: " + value);
    }

    // Preserve historical Java narrowing/saturation for old Double payloads, including overflow.
    // Only exact payloads use the checked conversion above.
    private Object fromLegacyDouble(TapNumberValue tapValue) {
        TapNumber tapNumber = tapValue.getTapType();
        if(tapNumber != null) {
            Integer scale = tapNumber.getScale();
            if(scale == null || scale == 0) {
                if (tapNumber.getMaxValue() == null || tapNumber.getMinValue() == null)
                    return tapValue.getValue();
                if(tapNumber.getMaxValue().compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) <= 0 && tapNumber.getMinValue().compareTo(BigDecimal.valueOf(Long.MIN_VALUE)) >= 0) {
                    long maxValue = tapNumber.getMaxValue().longValue();
                    long minValue = tapNumber.getMinValue().longValue();
                    if(Byte.MAX_VALUE >= maxValue && Byte.MIN_VALUE <= minValue) {
                        return tapValue.getValue().byteValue();
                    } else if(Short.MAX_VALUE >= maxValue && Short.MIN_VALUE <= minValue) {
                        return tapValue.getValue().shortValue();
                    } else if(Integer.MAX_VALUE >= maxValue && Integer.MIN_VALUE <= minValue) {
                        return tapValue.getValue().intValue();
                    } else {
                        return tapValue.getValue().longValue();
                    }
                } else {
                    return BigDecimal.valueOf(tapValue.getValue());
                }
            } else {
                if((tapNumber.getBit() != null && tapNumber.getBit() == 32) && (tapNumber.getFixed() == null || !tapNumber.getFixed())) {
                    BigDecimal minValue = tapNumber.getMinValue();
                    BigDecimal maxValue = tapNumber.getMaxValue();
                    if(minValue != null && maxValue != null &&
                            minValue.compareTo(BigDecimal.valueOf(-Float.MAX_VALUE)) >= 0 &&
                            BigDecimal.valueOf(Float.MAX_VALUE).compareTo(maxValue) >= 0) {
                        Double d = tapValue.getValue();
                        if(d != null)
                            return d.floatValue();
                    }

                }
                return tapValue.getValue();
            }
        }

        return tapValue.getValue();
    }

    private BigDecimal toDecimal(Number value) {
        if (value instanceof BigDecimal) return (BigDecimal) value;
        if (value instanceof BigInteger) return new BigDecimal((BigInteger) value);
        // Preserve integral precision; Float uses its shortest decimal representation,
        // rather than expanding its binary approximation via doubleValue().
        return new BigDecimal(value.toString());
    }
}
