package org.permanent.permanent.repositories

import org.permanent.permanent.network.IPromoListener

interface IStorageRepository {

    fun redeemGiftCode(code: String, listener: IPromoListener)
}
