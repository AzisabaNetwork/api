package net.azisaba.api.server.schemas

import net.azisaba.api.server.DatabaseManager
import net.azisaba.api.server.ServerConfig
import net.azisaba.api.server.util.Util
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.dao.id.IdTable
import org.jetbrains.exposed.v1.core.dao.id.IntIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.like
import org.jetbrains.exposed.v1.dao.Entity
import org.jetbrains.exposed.v1.dao.EntityClass
import org.jetbrains.exposed.v1.dao.IntEntity
import org.jetbrains.exposed.v1.dao.IntEntityClass
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.util.UUID

object LuckPerms {
    object PlayersTable : IdTable<String>(ServerConfig.instance.database.databaseNames.luckPermsTablePrefix + "players") {
        override val id = varchar("uuid", 36).entityId()
        val username = varchar("username", 16).uniqueIndex()
        val primaryGroup = varchar("primary_group", 36)
    }

    class Players(id: EntityID<String>) : Entity<String>(id) {
        companion object : EntityClass<String, Players>(PlayersTable) {
            val getUsernameById: (id: UUID) -> String? = Util.memoize(1000 * 60 * 10) { id -> // 10 minutes
                transaction(DatabaseManager.luckPerms) {
                    Players.findById(id.toString())?.username
                }
            }
        }

        val username by PlayersTable.username
        val primaryGroup by PlayersTable.primaryGroup
    }

    object UserPermissionsTable : IntIdTable(ServerConfig.instance.database.databaseNames.luckPermsTablePrefix + "user_permissions") {
        val uuid = varchar("uuid", 36)
        val permission = varchar("permission", 200)
        val value = bool("value")
        val server = varchar("server", 36)
        val world = varchar("world", 36)
        val expiry = long("expiry")
        val contexts = varchar("contexts", 200)
    }

    class UserPermissions(id: EntityID<Int>) : IntEntity(id) {
        companion object : IntEntityClass<UserPermissions>(UserPermissionsTable) {
            val getGroupsForPlayer: (uuid: UUID) -> List<UserPermissions> = Util.memoize(1000 * 30) { // 30 seconds
                transaction(DatabaseManager.luckPerms) {
                    UserPermissions
                        .find {
                            (UserPermissionsTable.uuid eq it.toString()) and
                                    (UserPermissionsTable.permission like "group.%") and
                                    (UserPermissionsTable.value eq true)
                        }
                        .sortedByDescending { GroupPermissions.getGroupWeight(it.permission.removePrefix("group.")) }
                        .toList()
                }
            }

            fun hasAnyGroup(uuid: UUID, vararg groups: String, server: String = "global"): Boolean =
                getGroupsForPlayer(uuid).any {
                    it.server == server &&
                            it.world == "global" &&
                            groups.contains(it.permission.removePrefix("group."))
                }

            val getPermissions = Util.memoize<UUID, List<UserPermissions>>(1000 * 60) {
                transaction(DatabaseManager.luckPerms) {
                    UserPermissions.find { UserPermissionsTable.uuid eq it.toString() }.toList()
                }
            }

            fun getPurchasedProductIds(uuid: UUID): Set<Long> = transaction(DatabaseManager.luckPerms) {
                val prefix = "azisaba.store."
                UserPermissions.find {
                    (UserPermissionsTable.uuid eq uuid.toString()) and
                            (UserPermissionsTable.permission like "$prefix%") and
                            (UserPermissionsTable.value eq true) and
                            (UserPermissionsTable.server eq "global") and
                            (UserPermissionsTable.world eq "global") and
                            (UserPermissionsTable.contexts eq "{}") and
                            (UserPermissionsTable.expiry eq 0L)
                }.mapNotNull { it.permission.substringAfter(prefix).toLongOrNull() }.toSet()
            }

            fun setPermission(uuid: UUID, node: String, value: Boolean, server: String = "global", world: String = "global", expiry: Long = 0, contexts: String = "{}") {
                transaction(DatabaseManager.luckPerms) {
                    UserPermissionsTable.deleteWhere {
                        UserPermissionsTable.uuid eq uuid.toString() and
                                (UserPermissionsTable.permission eq node) and
                                (UserPermissionsTable.server eq server) and
                                (UserPermissionsTable.world eq world) and
                                (UserPermissionsTable.contexts eq contexts)
                    }
                    UserPermissionsTable.insert {
                        it[UserPermissionsTable.uuid] = uuid.toString()
                        it[UserPermissionsTable.permission] = node
                        it[UserPermissionsTable.value] = value
                        it[UserPermissionsTable.server] = server
                        it[UserPermissionsTable.world] = world
                        it[UserPermissionsTable.expiry] = expiry
                        it[UserPermissionsTable.contexts] = contexts
                    }
                }
            }
        }

        val uuid by UserPermissionsTable.uuid
        val permission by UserPermissionsTable.permission
        val value by UserPermissionsTable.value
        val server by UserPermissionsTable.server
        val world by UserPermissionsTable.world
        val expiry by UserPermissionsTable.expiry
        val contexts by UserPermissionsTable.contexts
    }

    object GroupPermissionsTable : IntIdTable(ServerConfig.instance.database.databaseNames.luckPermsTablePrefix + "group_permissions") {
        val name = varchar("name", 36)
        val permission = varchar("permission", 200)
        val value = bool("value")
        val server = varchar("server", 36)
        val world = varchar("world", 36)
        val expiry = integer("expiry")
        val contexts = varchar("contexts", 200)
    }

    class GroupPermissions(id: EntityID<Int>) : IntEntity(id) {
        companion object : IntEntityClass<GroupPermissions>(GroupPermissionsTable) {
            val getGroupWeight: (name: String) -> Long = Util.memoize(1000 * 60 * 60 * 2) { // 2 hours
                transaction(DatabaseManager.luckPerms) {
                    GroupPermissions
                        .find {
                            (GroupPermissionsTable.name eq it) and
                                    (GroupPermissionsTable.permission like "weight.%") and
                                    (GroupPermissionsTable.value eq true)
                        }
                        .limit(1)
                        .firstOrNull()
                        ?.permission
                        ?.removePrefix("weight.")
                        ?.toLong()
                        ?: 0
                }
            }

            val getPermissions = Util.memoize<String, List<GroupPermissions>>(1000 * 60) {
                transaction(DatabaseManager.luckPerms) {
                    GroupPermissions.find { GroupPermissionsTable.name eq it }.toList()
                }
            }
        }

        val name by GroupPermissionsTable.name
        val permission by GroupPermissionsTable.permission
        val value by GroupPermissionsTable.value
        val server by GroupPermissionsTable.server
        val world by GroupPermissionsTable.world
        val expiry by GroupPermissionsTable.expiry
        val contexts by GroupPermissionsTable.contexts
    }
}
