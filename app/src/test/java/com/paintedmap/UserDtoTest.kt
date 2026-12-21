package com.paintedmap

import com.paintedmap.data.remote.dto.UserDTO
import com.paintedmap.data.remote.mapper.InvalidPayloadException
import com.paintedmap.data.remote.mapper.toDomain
import com.paintedmap.domain.model.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

@OptIn(ExperimentalCoroutinesApi::class)
class UserDtoToDomainTest {
    private val testDispatcher = StandardTestDispatcher()

    @Test
    fun testIdZero() {
        val u = UserDTO(
            id = 0,
            nickname = "EgorOsoka",
            name = "Egor_Osoka",
            subsCount = 0,
            authorsCount = 0,
            regionsCount = 0
        )
        val error = assertThrows(InvalidPayloadException::class.java) {
            u.toDomain()
        }
        assertEquals("Некорректный id пользователя: 0", error.message)
    }

    @Test
    fun testIdMinus() {
        val u = UserDTO(
            id = -100,
            nickname = "EgorOsoka",
            name = "Egor_Osoka",
            subsCount = 0,
            authorsCount = 0,
            regionsCount = 0
        )
        val error = assertThrows(InvalidPayloadException::class.java) {
            u.toDomain()
        }
        assertEquals("Некорректный id пользователя: -100", error.message)
    }

    @Test
    fun testNicknameEmpty() {
        val u = UserDTO(
            id = 1,
            nickname = "",
            name = "Egor_Osoka",
            subsCount = 0,
            authorsCount = 0,
            regionsCount = 0
        )
        val error = assertThrows(InvalidPayloadException::class.java) {
            u.toDomain()
        }
        assertEquals("Пустой nickname", error.message)
    }

    @Test
    fun testNicknameSpace() {
        val u = UserDTO(
            id = 1,
            nickname = " ",
            name = "Egor_Osoka",
            subsCount = 0,
            authorsCount = 0,
            regionsCount = 0
        )
        val error = assertThrows(InvalidPayloadException::class.java) {
            u.toDomain()
        }
        assertEquals("Пустой nickname", error.message)
    }

    @Test
    fun testNicknameTab() {
        val u = UserDTO(
            id = 1,
            nickname = "    ",
            name = "Egor_Osoka",
            subsCount = 0,
            authorsCount = 0,
            regionsCount = 0
        )
        val error = assertThrows(InvalidPayloadException::class.java) {
            u.toDomain()
        }
        assertEquals("Пустой nickname", error.message)
    }

    @Test
    fun testName() {
        val u = UserDTO(
            id = 1,
            nickname = "EgorOsoka",
            name = "Egor Osoka",
            subsCount = 0,
            authorsCount = 0,
            regionsCount = 0
        )
        val error = assertThrows(InvalidPayloadException::class.java) {
            u.toDomain()
        }
        assertEquals("Некорректное имя пользователя: Egor Osoka", error.message)
    }

    @ParameterizedTest
    @MethodSource("divisionCases")
    fun returnsQuotient(u: UserDTO, expectedMessage: String) {
        val error = assertThrows(InvalidPayloadException::class.java) {
            u.toDomain()
        }
        assertEquals("Счётчики не могут быть отрицательными", error.message)
    }

    companion object {
        @JvmStatic
        fun divisionCases() = listOf(
            Arguments.of(UserDTO(
                id = 1,
                nickname = "EgorOsoka",
                name = "Egor_Osoka",
                subsCount = -4,
                authorsCount = 0,
                regionsCount = 0
            ), "Счётчики не могут быть отрицательными"),
            Arguments.of(UserDTO(
                id = 1,
                nickname = "EgorOsoka",
                name = "Egor_Osoka",
                subsCount = 0,
                authorsCount = -4,
                regionsCount = 0
            ), "Счётчики не могут быть отрицательными"),
            Arguments.of(UserDTO(
                id = 1,
                nickname = "EgorOsoka",
                name = "Egor_Osoka",
                subsCount = 0,
                authorsCount = 0,
                regionsCount = -4
            ), "Счётчики не могут быть отрицательными"),
            Arguments.of(UserDTO(
                id = 1,
                nickname = "EgorOsoka",
                name = "Egor_Osoka",
                subsCount = 0,
                authorsCount = -4,
                regionsCount = -4
            ), "Счётчики не могут быть отрицательными"),
            Arguments.of(UserDTO(
                id = 1,
                nickname = "EgorOsoka",
                name = "Egor_Osoka",
                subsCount = -4,
                authorsCount = 0,
                regionsCount = -4
            ), "Счётчики не могут быть отрицательными"),
            Arguments.of(UserDTO(
                id = 1,
                nickname = "EgorOsoka",
                name = "Egor_Osoka",
                subsCount = -4,
                authorsCount = -4,
                regionsCount = 0
            ), "Счётчики не могут быть отрицательными"),
            Arguments.of(UserDTO(
                id = 1,
                nickname = "EgorOsoka",
                name = "Egor_Osoka",
                subsCount = -4,
                authorsCount = -4,
                regionsCount = -4
            ), "Счётчики не могут быть отрицательными"),
        )
    }

    @Test
    fun testOk() {
        val u = UserDTO(
            id = 1,
            nickname = "EgorOsoka",
            name = "Egor_Osoka",
            subsCount = 0,
            authorsCount = 0,
            regionsCount = 0
        )
        val user = u.toDomain()
        assertEquals(User(1, "EgorOsoka", "Egor_Osoka", 0, 0, 0), user)
    }
}