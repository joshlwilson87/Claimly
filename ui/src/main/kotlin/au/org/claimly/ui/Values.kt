package au.org.claimly.ui
import java.math.BigDecimal
import java.time.LocalDate
internal fun cents(value:String):Long? = try { if(!value.trim().matches(Regex("[0-9]+(\\.[0-9]{1,2})?"))) null else BigDecimal(value.trim()).movePointRight(2).longValueExact() } catch(e:ArithmeticException){null}
internal fun decimal(value:Long):String = BigDecimal.valueOf(value,2).toPlainString()
internal fun money(value:Long):String = "AUD $"+decimal(value)
internal fun validDate(value:String):Boolean = try { LocalDate.parse(value).toString()==value } catch(e:Exception){false}
