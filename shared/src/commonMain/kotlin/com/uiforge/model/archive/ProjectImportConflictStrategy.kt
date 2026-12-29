package com.uiforge.model.archive

/**
 * 导入项目遇到同名目录时的冲突解决策略。
 */
enum class ProjectImportConflictStrategy {
    /** 保留两者，自动重命名添加数字后缀（例如 Project_2） */
    KEEP_BOTH,

    /** 覆盖已有工程，原子替换现有目录 */
    OVERWRITE,

    /** 取消当前导入操作 */
    CANCEL
}
