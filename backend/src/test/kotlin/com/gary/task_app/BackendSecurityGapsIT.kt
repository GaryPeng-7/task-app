package com.gary.task_app

import com.gary.task_app.user.UserRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import org.springframework.transaction.annotation.Transactional

@Transactional
class BackendSecurityGapsIT: IntegrationTestBase() {

    @Autowired
    private lateinit var userRepository: UserRepository

    @Test
    fun `duplicate registration returns 409 and does not create another user`() {
        val requestBody = """
            {
              "email": "duplicate@example.com",
              "password": "pw12345"
            }
        """.trimIndent()

        mockMvc.post("/api/auth/register") {
            contentType = MediaType.APPLICATION_JSON
            content = requestBody
        }.andExpect {
            status { isCreated() }
        }

        val userCountBeforeDuplicate = userRepository.count()

        mockMvc.post("/api/auth/register") {
            contentType = MediaType.APPLICATION_JSON
            content = requestBody
        }.andExpect {
            status { isConflict() }
        }

        assertEquals(
            userCountBeforeDuplicate,
            userRepository.count(),
            "A rejected duplicate registration must not create another user"
        )
    }

    @Test
    fun `given invalid JWT, when protected endpoint is requested, then 401`() {
        mockMvc.get("/api/me") {
            header("Authorization", "Bearer definitely-not-a-valid-jwt")
        }.andExpect { status { isUnauthorized() }}
    }

    @Test
    fun `user cannot update another users block and subject stays unchanged`() {
        val ownerToken = registerAndLogin("update-owner@example.com")
        val attackerToken = registerAndLogin("update-attacker@example.com")

        val blockId = createBlock(ownerToken, "Original subject")

        mockMvc.patch("/api/blocks/$blockId") {
            header("Authorization", "Bearer $attackerToken")
            contentType = MediaType.APPLICATION_JSON
            content = """
                {
                "subject": "Changed by attacker"
                }
            """.trimIndent()
        }.andExpect {
            status { isNotFound() }
        }

        mockMvc.get("/api/blocks?date=2026-09-14") {
            header("Authorization", "Bearer $ownerToken")
        }.andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(1) }
            jsonPath("$[0].id") { value(blockId) }
            jsonPath("$[0].subject") { value("Original subject") }
        }

    }


    @Test
    fun `unauthenticated reorder returns 401 and leaves order unchanged`() {
        val token = registerAndLogin("update-owner@example.com")

        val block1 = createBlock(token, "subject1")
        val block2 = createBlock(token, "subject2")

        val requestBody = """
                {
                "blockDate": "2026-09-14",
                "orderIds": ["$block2", "$block1"]
                }
        """.trimIndent()

        mockMvc.patch("/api/blocks/reorder") {
            contentType = MediaType.APPLICATION_JSON
            content = requestBody
        }.andExpect {
            status { isUnauthorized() }
        }

        mockMvc.get("/api/blocks?date=2026-09-14") {
            header("Authorization", "Bearer $token")
        }.andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(2) }
            jsonPath("$[0].id") { value(block1) }
            jsonPath("$[1].id") { value(block2) }
        }
    }
}
