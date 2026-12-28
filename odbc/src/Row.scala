package io.github.quafadas.odbc

import java.util.NoSuchElementException

/** What goes into a query, and comes out of a row. SQL types without an entry here (dates, uniqueidentifier, ...) are
  * represented as `String`.
  */
type SqlValue = Boolean | Int | Long | Double | BigDecimal | String | Array[Byte]

/** A query parameter. `None` is SQL `NULL`. */
type Param = SqlValue | Option[SqlValue]

/** A row, detached from the cursor: it stays valid after the next one is fetched.
  *
  * Indices are zero based. Names are case insensitive.
  */
final class Row(val columns: IndexedSeq[String], val values: IndexedSeq[Option[SqlValue]]):

  /** The value, or an exception if it is `NULL`. */
  def get[A: Decoder](index: Int): A =
    opt[A](index).getOrElse(throw NoSuchElementException(s"Column $index (${columns(index)}) is NULL"))

  def get[A: Decoder](name: String): A = get[A](indexOf(name))

  def opt[A](index: Int)(using decoder: Decoder[A]): Option[A] = values(index).map { value =>
    decoder.decode
      .lift(value)
      .getOrElse(
        throw IllegalArgumentException(
          s"Column $index (${columns(index)}) can't be read as ${decoder.name}, it is a ${value.getClass.getSimpleName}"
        )
      )
  }

  def opt[A: Decoder](name: String): Option[A] = opt[A](indexOf(name))

  private def indexOf(name: String): Int = columns.indexWhere(_.equalsIgnoreCase(name)) match
    case -1 => throw NoSuchElementException(s"No column '$name' in ${columns.mkString(", ")}")
    case i  => i
end Row

/** Reads a column as `A`. The conversions provided never lose information. */
final class Decoder[A](val name: String, val decode: PartialFunction[SqlValue, A])

object Decoder:
  given Decoder[Boolean] = Decoder("Boolean", { case b: Boolean => b })
  given Decoder[Int] = Decoder("Int", { case i: Int => i })
  given Decoder[Long] = Decoder(
    "Long",
    {
      case l: Long => l
      case i: Int  => i.toLong
    }
  )
  given Decoder[Double] = Decoder(
    "Double",
    {
      case d: Double => d
      case i: Int    => i.toDouble
    }
  )
  given Decoder[BigDecimal] = Decoder(
    "BigDecimal",
    {
      case d: BigDecimal => d
      case l: Long       => BigDecimal(l)
      case i: Int        => BigDecimal(i)
    }
  )
  given Decoder[String] = Decoder("String", { case s: String => s })
  given Decoder[Array[Byte]] = Decoder("Array[Byte]", { case b: Array[Byte] => b })
end Decoder
