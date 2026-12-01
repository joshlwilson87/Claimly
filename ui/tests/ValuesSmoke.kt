package au.org.claimly.ui
fun main(){ check(cents("12.34")==1234L); check(cents("0")==0L); check(cents("1.001")==null); check(cents("-1")==null); check(cents("999999999999999999999")==null); check(decimal(1)=="0.01"); check(validDate("2024-02-29")); check(!validDate("2025-02-29")); println("8 checks passed") }
