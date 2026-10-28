package com.saldovault.core

/** The form asks for the bank's total debit, which already includes its fee. */
data class TransferAmounts(val principal:Money,val received:Money,val fee:Money) {
    companion object {
        fun fromTotal(total:Money,fee:Money,destination:Currency,received:Money?):TransferAmounts {
            require(total.currency==fee.currency&&fee.minor>=0)
            val principal=Money(Math.subtractExact(total.minor,fee.minor),total.currency);require(principal.minor>0)
            val credit=if(destination==total.currency)principal else requireNotNull(received)
            require(credit.currency==destination&&credit.minor>0)
            return TransferAmounts(principal,credit,fee)
        }
    }
}
