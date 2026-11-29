# Compatible exact numbers in TapNumberValue

`TapNumberValue` still extends `AbsBasicTapValue<Double, TapNumber>`. Existing
constructors, `getValue()`, `setValue(Double)`, and `value(Double)` retain their
Double contract, including calls through `TapValue` and unchanged plugin bytecode.

New producers use `ofNumber(number)` / `setNumberValue(number)`; new consumers use
`getNumberValue()`. Supported payloads are BigDecimal, BigInteger, Long, Integer,
Short, Byte, Float and Double. Unsupported Number implementations are rejected by
this new API before they reach serialization. Exactly one payload slot is active;
assigning a different Double or null clears the previous payload. Reassigning the
same Double view through `setValue`/`value` preserves an exact payload, so Bean
mappers cannot overwrite it with its own rounded view. Use `setNumberValue` to
explicitly replace the representation, even with the same Double view. Instances
are mutable and not thread safe.

The legacy `getValue()` returns a Double view and never throws solely because the
payload is exact. This view can round large integers/decimals or overflow to
infinity, just as the old input codec did. It does not modify the stored value.
Internal numeric consumers, both codec filters, and serializers use
`getNumberValue()` instead. Existing third-party consumers must migrate to that
method to gain precision preservation; binary compatibility alone cannot make a
Double-returning API lossless.

## Default codecs

The input codec retains BigDecimal, BigInteger and Long values outside the safe
53-bit integer range. Other Number inputs, including custom implementations, keep
the legacy doubleValue conversion. Float-to-Double widening preserves the Float's
binary value. Long-to-Double conversion is not generally lossless. Finite decimal
strings parse as BigDecimal; Boolean and non-finite strings retain the Double path.
The previously disabled global Number-to-TapValue registration remains disabled.

The output codec preserves historical conversion for Double payloads, including
truncation/narrowing and permissive decimal handling. Missing integer bounds now
allow Double passthrough rather than a null-pointer failure. New non-Double
payloads use compatible target conversion: reducing a nonzero scale uses HALF_UP (`123.455` to scale 2 is `123.46`, `-123.455` is `-123.46`);
scale 0 truncates toward zero only for targets declaring a bit width
and no floating marker (`123.9` to INT is `123`, `-123.9` is `-123`).
Scale-zero decimal targets without a bit width, including real DSL mappings
with precision-derived min/max, use HALF_UP
(`2.9` to DECIMAL(18,0) is `3`, `-2.9` is `-3`) and return BigDecimal.
Oracle NUMBER(p,0) follows this decimal rule: it returns BigDecimal, including
values that fit Long. It is not an integer-width declaration.
For mapped decimal/integer targets, unsigned and declared bounds/precision checks
apply after conversion, so rounding carry that exceeds a declared capacity is rejected.
`precisionDeclared`, `scaleDeclared` and `boundsDeclared` distinguish hard constraints
from matching hints. Mapping precision/scale ranges, prefer values and defaults
remain available for type matching, but do not by themselves impose record-level
rounding or capacity checks. Parsed DDL precision/scale parameters impose coefficient
precision validation after exact scale alignment (including padding). Declared negative
scale rounds to positions left of the decimal point: NUMBER(10,-2) accepts
999999999900, but rejects 1E+12 and a rounding carry to that value. Without declared
scale, DDL precision ignores trailing fractional zeros for validation without changing
the output representation, but counts integer zeros implied by a negative scale:
NUMBER(1) accepts 1.0 and NUMBER(10) rejects 1E+10. A selected literal spec scale is
instead recorded as `scaleUpperLimit`: conversion rounds only when the
input scale exceeds that limit and never adds zeros. A literal is selected only
when no DDL parameter, prefer value or default overrides it. In particular, money
scale=2 preserves cents, while Mongo DECIMAL128 scale=1000 does not pad small values.
Literal spec precision remains a matching hint, since some integer specs express
byte widths or approximate precision there. Explicit value ranges and integer
storage widths determine capacity first. If neither is present, a selected literal
precision supplies derived fixed-decimal bounds. Decimal floating-point specs must
supply explicit exponent-aware ranges instead: HANA SMALLDECIMAL uses
±9.999999999999999E+384, while unqualified HANA DECIMAL and DB2 DECFLOAT
use ±9.999999999999999999999999999999999E+6144. HANA DECIMAL(p,s)
continues to enforce its declared precision/scale. These amplitude checks do not
validate coefficient precision, subnormal limits or database-specific rounding;
the database remains responsible for those rules.
See [SAP numeric types](https://help.sap.com/docs/SAP_HANA_PLATFORM/4fe29514fd584807ac9f2a04f6754767/4ee2f261e9c44003807d08ccc2e249ac.html)
and [IBM numeric limits](https://www.ibm.com/docs/en/db2-for-zos/13.0.0?topic=sql-limits-in-db2-zos).
Ignoring a matching-only positive scale must never imply an integer target.
Explicit value ranges and integral storage widths retain bounds checks. This avoids applying a preferred (20,8) to an unqualified Oracle NUMBER,
or Mongo DECIMAL128's default (30,10) to its 34-digit coefficient.
This is not a complete model of every database's intrinsic numeric capacity; sink
validation still applies. Manually constructed and old serialized TapNumber objects
have null provenance flags and retain the previous explicit-constraint contract;
false marks matching-only metadata. Unsigned validation uses the
converted value, so `-0.4` rounded to zero is accepted. Trailing zeros require no rounding.
These rules also apply to decimal strings parsed by the input codec. Explicit
binary floating targets (`binaryFloat=true`, or the dedicated TapFloat/TapDouble/
TapCoefficientFloat classes) permit IEEE
rounding but reject finite overflow. TapFloat always returns Float and TapDouble always returns Double, including
legacy specs whose bit denotes bytes. For plain TapNumber, bit 32 returns Float;
other widths and absent bit return Double. Floating conversion ignores decimal scale, precision and all
min/max mapping bounds, including explicit bounds: these describe type matching,
and may contain decimal precision or integer-width limits rather than IEEE capacity.
Finite conversion overflow is rejected; unsigned checks apply to the original
value, including negative values that would underflow to zero. Existing non-finite
Float payload passthrough is unchanged. These rules apply only to non-Double payloads;
legacy Double conversion remains unchanged. `fixed=false` alone never selects
binary conversion: BigQuery NUMERIC/BIGNUMERIC, DB2/Snowflake DECFLOAT and
Oracle/OceanBase-Oracle FLOAT keep decimal semantics, with validation limited to
declared constraints.
An absent declaration on a plain TapNumber conservatively retains the decimal
path; it does not guess from the connector name, precision or bit width.
Scale-zero decimal BigDecimal results
above likewise describe exact payloads, not a change to legacy Double result types.
A bit width with absent `fixed` and no decimal scale range/default identifies an integer;
when its scale is absent it uses integer truncation too. Decimal specs such as
Doris/SelectDB decimal can carry a bit width for storage without declaring an
integer: their unqualified scale/precision defaults remain matching hints, while
explicit decimal(p,0) uses decimal HALF_UP rounding. Other null-scale targets
do not imply integer conversion for exact values.
Precision-only targets validate declared precision even when scale and fixed are absent.
Explicit scale=0 integer targets with bit width but without either bound return
Long when it fits, otherwise BigInteger; no implicit 64-bit capacity is imposed. Bounded integer targets
continue to choose their representation from the declared range.
Unconstrained targets preserve the original Number representation. Float-to-decimal
conversion uses the shortest decimal string, not a binary expansion.

An exact payload's default TapNumber is intentionally unbounded: inferring a target
column's capacity from one record could under-size it for subsequent records.
Consumers must handle absent bounds. Double's default type keeps its historical
bounds and its historical output conversion.

## Serialization and rollout

V2 retains existing numeric tags and the TapValue `value` entry. Legacy Double
bytes are unchanged. New readers accept old Double bytes. Exact numbers preserve
value, representation and metadata through nested events and repeated recovery.

The runner's JsonParser uses instance-local numeric adapters, without replacing
Fastjson's global numeric adapters. Read paths consult live host/global deserializer
registrations, including registrations added or replaced after parser construction
and class-aware reads. Type checks delegate to the live global ParserConfig, including
safe mode, accept/deny policy and handlers. Default Bean readers keep the host
metadata but isolate their field adapter caches. Write paths retain live custom
writers, filters and property naming strategies from the global SerializeConfig;
the exact TapNumberValue adapter remains local. Its metadata field names follow the
host property naming strategy; readers accept both historical camelCase and the
standard Fastjson naming strategies. Nested originValue objects use the host's
normal typed deserialization; only numeric schema/envelope metadata bypasses
special-key handling; rejected originValue types still fail under the host policy.
Default Bean writers also keep field caches local, preventing either host-first or
runner-first serialization from changing the other configuration. Host Bean metadata
(including runtime class features) is reused; the pinned Fastjson 1.2.83 exposes it
only through protected fields: beanInfo is read once per local writer and live filter
references are copied at write time. The host writer and its fast ASM path are not
modified. Explicit per-call loaders use a scoped context loader restored on success
or failure; type checks continue to use the host policy. Custom
reader/writer implementations retain their own behavior. Fastjson retains its existing
field adapter caching behavior within each configuration after first use. Finite legacy Double payloads retain a numeric
`value`; exact representations use a `numberType` and textual number in a `value`
object. Non-finite floats and signed zero also use this explicit form. Numeric
schema subtypes are restored using a fixed allowlist and `typeName`. Malformed
explicit representations fail clearly. Numeric envelopes carry no Java collection
class metadata, including in toJsonWithClass/fromJsonWithClass round trips. The
codec removes redundant numeric parsing from the serialization path.

Direct Fastjson calls and other JSON libraries continue using their own adapters;
the legacy value getter exposes a Double view; bean introspection may also expose
the new numberValue property. Reassigning the Double view after numberValue does
not erase the exact payload, independent of the JSON property order. Their JSON
shape is not the runner transport format and does not promise the original Number
subtype or special float representation.
The runner also accepts bean JSON's non-null numberValue in preference to the
legacy Double view; a null/absent numberValue retains the legacy value fallback.
Use the runner's JsonParser for exact-number transport. JsonParser retains its existing convention of disabling
circular-reference detection; it is not an object-identity/cyclic-graph transport.

Native Java serialization retains the original computed serialVersionUID
(`7726157022888528681`) and default stream protocol. Old/new streams can be read
in either direction without InvalidClassException. This does **not** repair the
historical omission of inherited TapValue fields: Double payload, tapType and
origin metadata were never serialized. An old reader ignores the new numberValue
field. Do not use native Java serialization for event transport or exact-number
rollout; a framework-wide TapValue serialization design is separate work.

Upgrade API and runner together, and deploy the companion community/enterprise
spec declarations before enabling exact producers for binary floating targets.
Old specs containing only fixed=false do not provide a binary declaration. With a
new API/runner, an old connector mapping float/double to plain TapNumber follows
the decimal path: exact values can be delivered to a sink as BigDecimal instead
of Float/Double. Previously serialized/cached schemas lack constraint provenance
and can still round by old hints or throw `Number exceeds target precision` or
`Number outside target bounds` for legal floating values. Existing Double payloads
keep their historical path. Install the companion connector specs and refresh
cached/discovered schemas before enabling exact producers; upgrading the PDK
alone is insufficient. This also applies to private/custom connectors. New specs
on an old PDK ignore the declaration and do not enable exact-number transport.
No fixed/bounds heuristic is used as fallback, because that would reintroduce
silent decimal-to-Double loss. Dedicated TapFloat/TapDouble and resolved
TapCoefficientFloat mappings remain supported without the flag. An unresolved
TapCoefficientFloat follows its bit width (32 means Float, otherwise Double);
normal coefficient mappings resolve it to TapFloat/TapDouble first.
The nullable declaration/provenance Booleans survive schema clone, JSON and V2; native
TapNumber streams retain UID 4662236301878730205 (old readers ignore the field,
new readers default it to null).

Do not route new
exact wire representations to older runners/engines. Old plugins continue to work
through the Double view; exact consumption requires the new API. This change does
not update engine-side consumers in other repositories.

## Validation

Tests compile unchanged legacy client source against the original API, then run
its bytecode against the new API. They also load the original class in isolation
to verify native Java UID and stream compatibility in both directions, including
the historical omission of inherited fields.

Coverage includes both filter paths and callbacks, large Long values, decimal
extremes, target checks, legacy Double behavior, trailing zeros, unsupported Number
handling, unchanged V2 Double bytes, nested V2 recovery, local JSON registration,
JSON schema subtypes, malformed JSON, and exact values across registries.

```sh
TZ=Asia/Shanghai mvn -B -pl plugin-kit/tapdata-api,plugin-kit/tapdata-pdk-runner -am test -Dproject.build.sourceEncoding=UTF-8
```

The existing CommonUtils date-string test assumes Asia/Shanghai.


The spec matrix snapshots every numeric entry from both connector repositories,
including query-only and template entries, and exercises ten value magnitudes in
both filters with exact and legacy payloads. This inventory checks binary conversion,
absence of decimal-to-binary narrowing, and legacy compatibility; it does not
infer correct decimal capacity from the generated target itself.
A second 771-entry property matrix requires each non-binary mapping to accept its
own min/max without changing their numeric values and forbids padding in unqualified
literal-scale conversions. Binary bounds are checked against IEEE capacity by the
magnitude matrix. Independent runtime DDL/spec tests assert legal values for Oracle NUMBER/NUMBER(*,8), JSON,
Kafka, CSV, ActiveMQ, Snowflake DECFLOAT, Mongo DECIMAL128 and HANA DECIMAL,
plus declared NUMBER(p,s) rounding/overflow and NUMBER(p,0) BigDecimal semantics. Legacy results are compared with a
frozen origin/main codec. Regenerate the snapshot with:

```sh
python3 scripts/snapshot-number-specs.py /path/to/community /path/to/enterprise
```

This matrix validates mapping/codec contracts. It does not replace database sink
acceptance for a coordinated build, or the original nightly MongoDB scenarios.
