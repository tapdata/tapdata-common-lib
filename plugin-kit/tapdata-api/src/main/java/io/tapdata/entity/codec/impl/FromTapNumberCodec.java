package io.tapdata.entity.codec.impl;

import io.tapdata.entity.annotations.Implementation;
import io.tapdata.entity.codec.FromTapValueCodec;
import io.tapdata.entity.codec.TapDefaultCodecs;
import io.tapdata.entity.schema.type.TapNumber;
import io.tapdata.entity.schema.type.TapType;
import io.tapdata.entity.schema.value.TapNumberValue;

import java.math.BigDecimal;

@Implementation(value = FromTapValueCodec.class, type = TapDefaultCodecs.TAP_NUMBER_VALUE, buildNumber = 0)
public class FromTapNumberCodec implements FromTapValueCodec<TapNumberValue> {
    @Override
    public Object fromTapValue(TapNumberValue tapValue) {
        if(tapValue == null)
            return null;
        Number payload = tapValue.numberValue();
        if (payload != null && !(payload instanceof Double)) {
            return fromExactNumber(payload, tapValue.getTapType());
        }
        TapType tapType = tapValue.getTapType();
        TapNumber tapNumber = null;
        if(tapType instanceof TapNumber) {
            tapNumber = (TapNumber) tapType;
        }
        if(tapNumber != null) {
            Integer scale = tapNumber.getScale();
            if(scale == null || scale == 0) {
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

    // Exact inputs bypass the legacy Double view. Keep the existing integral target
    // selection and truncation semantics; decimal scale/precision remain the sink's job.
    private Object fromExactNumber(Number value, TapType type) {
        if (type instanceof TapNumber) {
            TapNumber number = (TapNumber) type;
            if ((number.getScale() == null || number.getScale() == 0)
                    && number.getMinValue() != null && number.getMaxValue() != null
                    && number.getMaxValue().compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) <= 0
                    && number.getMinValue().compareTo(BigDecimal.valueOf(Long.MIN_VALUE)) >= 0) {
                long max = number.getMaxValue().longValue();
                long min = number.getMinValue().longValue();
                BigDecimal exact = value instanceof BigDecimal ? (BigDecimal) value
                        : new BigDecimal(value.toString());
                if (Integer.MAX_VALUE >= max && Integer.MIN_VALUE <= min) {
                    // Double narrows to int with saturation, then truncates for byte/short.
                    int narrowed = exact.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0 ? Integer.MAX_VALUE
                            : exact.compareTo(BigDecimal.valueOf(Integer.MIN_VALUE)) < 0 ? Integer.MIN_VALUE : value.intValue();
                    if (Byte.MAX_VALUE >= max && Byte.MIN_VALUE <= min) return (byte) narrowed;
                    if (Short.MAX_VALUE >= max && Short.MIN_VALUE <= min) return (short) narrowed;
                    return narrowed;
                }
                return exact.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) > 0 ? Long.MAX_VALUE
                        : exact.compareTo(BigDecimal.valueOf(Long.MIN_VALUE)) < 0 ? Long.MIN_VALUE : value.longValue();
            }
        }
        return value;
    }

}
