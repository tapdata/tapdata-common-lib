package io.tapdata.entity.schema.type;

import io.tapdata.entity.codec.TapDefaultCodecs;
import io.tapdata.entity.codec.ToTapValueCodec;
import io.tapdata.entity.codec.impl.ToTapNumberCodec;
import io.tapdata.entity.schema.value.TapNumberValue;
import io.tapdata.entity.schema.value.TapValue;
import io.tapdata.entity.utils.InstanceFactory;

import java.math.BigDecimal;

import static io.tapdata.entity.simplify.TapSimplify.tapNumber;

public class TapNumber extends TapType {
    // Preserve the pre-binaryFloat Java stream identity.
    private static final long serialVersionUID = 4662236301878730205L;
    public TapNumber() {
        type = TYPE_NUMBER;
    }
    /**
     * 存储位数， 字节数， 不同数据库实现不一样
     * 数字的几位数， 小数点后面几位数
     *
     * 有bit是单精度， float(4), bit就是4
     *
     * 双精度， float(8, 2), length没有值， precision是8， scale是2， 小数点前8位， 小数点后2位
     */
    private Integer bit;
    public TapNumber bit(Integer bit) {
        this.bit = bit;
        return this;
    }

    /** Explicit binary floating-point declaration; null never implies binary floating point. */
    private Boolean binaryFloat;
    public TapNumber binaryFloat(Boolean binaryFloat) {
        this.binaryFloat = binaryFloat;
        return this;
    }
    public Boolean getBinaryFloat() { return binaryFloat; }
    public void setBinaryFloat(Boolean binaryFloat) { this.binaryFloat = binaryFloat; }

    // false: matching hint only. null retains the contract of manually built/old schemas.
    private Boolean precisionDeclared;
    public TapNumber precisionDeclared(Boolean value) { this.precisionDeclared = value; return this; }
    public Boolean getPrecisionDeclared() { return precisionDeclared; }
    public void setPrecisionDeclared(Boolean value) { this.precisionDeclared = value; }

    private Boolean scaleDeclared;
    public TapNumber scaleDeclared(Boolean value) { this.scaleDeclared = value; return this; }
    public Boolean getScaleDeclared() { return scaleDeclared; }
    public void setScaleDeclared(Boolean value) { this.scaleDeclared = value; }

    /** Selected literal spec scale is an upper limit; unlike DDL scale it never pads zeros. */
    private Integer scaleUpperLimit;
    public TapNumber scaleUpperLimit(Integer value) { this.scaleUpperLimit = value; return this; }
    public Integer getScaleUpperLimit() { return scaleUpperLimit; }
    public void setScaleUpperLimit(Integer value) { this.scaleUpperLimit = value; }

    private Boolean boundsDeclared;
    public TapNumber boundsDeclared(Boolean value) { this.boundsDeclared = value; return this; }
    public Boolean getBoundsDeclared() { return boundsDeclared; }
    public void setBoundsDeclared(Boolean value) { this.boundsDeclared = value; }

    private Boolean fixed;
    public TapNumber fixed(Boolean fixed) {
        this.fixed = fixed;
        return this;
    }

    private Boolean unsigned;
    public TapNumber unsigned(Boolean unsigned) {
        this.unsigned = unsigned;
        return this;
    }

    private Boolean zerofill;
    public TapNumber zerofill(Boolean zerofill) {
        this.zerofill = zerofill;
        return this;
    }
    private BigDecimal minValue;
    public TapNumber minValue(BigDecimal minValue) {
        this.minValue = minValue;
        return this;
    }
    private BigDecimal maxValue;
    public TapNumber maxValue(BigDecimal maxValue) {
        this.maxValue = maxValue;
        return this;
    }
    /**
     *
     */
    private Integer precision;
    public TapNumber precision(Integer precision) {
        this.precision = precision;
        return this;
    }
    private Integer scale;
    public TapNumber scale(Integer scale) {
        this.scale = scale;
        return this;
    }

    public Integer getBit() {
        return bit;
    }
    public void setBit(Integer bit) {
        this.bit = bit;
    }

//    public Long getMin() {
//        return min;
//    }
//    public void setMin(Long min) {
//        this.min = min;
//    }
//
//    public Long getMax() {
//        return max;
//    }
//    public void setMax(Long max) {
//        this.max = max;
//    }

    public Integer getPrecision() {
        return precision;
    }
    public void setPrecision(Integer precision) {
        this.precision = precision;
    }

    public Integer getScale() {
        return scale;
    }
    public void setScale(Integer scale) {
        this.scale = scale;
    }

    public Boolean getUnsigned() {
        return unsigned;
    }

    public void setUnsigned(Boolean unsigned) {
        this.unsigned = unsigned;
    }

    public Boolean getZerofill() {
        return zerofill;
    }

    public void setZerofill(Boolean zerofill) {
        this.zerofill = zerofill;
    }

    public BigDecimal getMinValue() {
        return minValue;
    }

    public void setMinValue(BigDecimal minValue) {
        this.minValue = minValue;
    }

    public BigDecimal getMaxValue() {
        return maxValue;
    }

    public void setMaxValue(BigDecimal maxValue) {
        this.maxValue = maxValue;
    }

    public Boolean getFixed() {
        return fixed;
    }

    public void setFixed(Boolean fixed) {
        this.fixed = fixed;
    }

    @Override
    public TapType cloneTapType() {
        return tapNumber()
                .fixed(fixed)
                .binaryFloat(binaryFloat)
                .precisionDeclared(precisionDeclared)
                .scaleDeclared(scaleDeclared)
                .scaleUpperLimit(scaleUpperLimit)
                .boundsDeclared(boundsDeclared)
                .bit(bit)
                .precision(precision)
                .scale(scale)
                .unsigned(unsigned)
                .zerofill(zerofill)
                .maxValue(maxValue)
                .minValue(minValue);
    }

    @Override
    public Class<? extends TapValue<?, ?>> tapValueClass() {
        return TapNumberValue.class;
    }

    @Override
    public ToTapValueCodec<?> toTapValueCodec() {
        return InstanceFactory.instance(ToTapValueCodec.class, TapDefaultCodecs.TAP_NUMBER_VALUE);
    }
}
