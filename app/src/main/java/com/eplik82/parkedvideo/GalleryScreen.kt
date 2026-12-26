package com.eplik82.parkedvideo

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template

/** Telefonis galeriist valitud videote loend auto ekraanil. */
class GalleryScreen(
    carContext: CarContext,
    private val videos: List<GalleryVideo>,
    private val onSelected: (Int) -> Unit,
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        // Auto piirab loendi pikkust; ülejäänud videod mängitakse järjest edasi.
        val limit = carContext.getCarService(ConstraintManager::class.java)
            .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        val list = ItemList.Builder()
        videos.take(limit).forEachIndexed { index, video ->
            val row = Row.Builder().setTitle(video.title).setOnClickListener {
                screenManager.pop()
                onSelected(index)
            }
            if (video.detail.isNotEmpty()) row.addText(video.detail)
            list.addItem(row.build())
        }
        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.gallery_title))
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}
