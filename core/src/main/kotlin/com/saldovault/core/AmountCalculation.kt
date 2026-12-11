package com.saldovault.core

import java.math.RoundingMode

enum class AmountOperation {
    ADD, SUBTRACT, MULTIPLY, DIVIDE;

    fun calculate(amount:String,operand:String,currency:Currency):Money {
        val first=Money.parse(amount,currency).decimal()
        val input=Digits.normalize(operand).trim()
        require(input.matches(Regex("[+-]?\\d{1,19}(?:\\.\\d{1,8})?"))) { "Enter a valid number." }
        val second=input.toBigDecimal()
        val result=when(this) {
            ADD->first+second
            SUBTRACT->first-second
            MULTIPLY->first*second
            DIVIDE->{
                require(second.signum()!=0) { "Cannot divide by zero." }
                first.divide(second,2,RoundingMode.HALF_EVEN)
            }
        }
        val minor=result.setScale(2,RoundingMode.HALF_EVEN).movePointRight(2).longValueExact()
        require(minor>0) { "The result must be greater than zero." }
        return Money(minor,currency)
    }
}
