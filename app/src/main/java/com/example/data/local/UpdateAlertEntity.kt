package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.ArticleCategory
import com.example.data.model.UpdateAlert

@Entity(tableName = "update_alerts")
data class UpdateAlertEntity(
    @PrimaryKey val id: String,
    val articleId: String,
    val title: String,
    val message: String,
    val categoryId: String,
    val timestampEpochMs: Long,
    val isUnread: Boolean,
    val isTestAlert: Boolean,
    val labelText: String = "",
) {
    fun toDomain(): UpdateAlert {
        val cat = ArticleCategory.fromId(categoryId)
        return UpdateAlert(
            id = id,
            articleId = articleId,
            title = title,
            message = message,
            category = cat,
            timestampEpochMs = timestampEpochMs,
            isUnread = isUnread,
            isTestAlert = isTestAlert,
            labelText = labelText.ifBlank { cat.shortLabel },
        )
    }

    companion object {
        fun fromDomain(alert: UpdateAlert): UpdateAlertEntity = UpdateAlertEntity(
            id = alert.id,
            articleId = alert.articleId,
            title = alert.title,
            message = alert.message,
            categoryId = alert.category.id,
            timestampEpochMs = alert.timestampEpochMs,
            isUnread = alert.isUnread,
            isTestAlert = alert.isTestAlert,
            labelText = alert.labelText,
        )
    }
}
